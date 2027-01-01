"""MédiDicte • Sauvegarde USB locale des seules lectures de « Comparer ma voix ».

Python 3.9+ et ADB. Par défaut, sélectionne le Pixel 9 et le SM-A526U1 en USB.
Utiliser --serial NUMERO pour un autre appareil. --bilan relit le PC hors ligne.
Chaque archive contient take.wav et take.json. Les manifestes JSONL immuables
désignent le ZIP par chemin relatif. Les audios restent personnels, en clair.
"""
import argparse
import hashlib
import io
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import uuid
import wave
import zipfile
from collections import defaultdict

REMOTE = "/sdcard/Android/data/org.diclair.ime/files/VoiceTrials"
MODELS = {"Pixel 9": "Pixel-9", "SM-A526U1": "Samsung-A52"}
LIMIT = 512 * 1024
ARCHIVE = re.compile(r"[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}\.zip")


def check(ok):
    if not ok:
        raise ValueError("Format ou intégrité incorrects")


def sha(data):
    return hashlib.sha256(data).hexdigest()


def validate(name, data):
    check(ARCHIVE.fullmatch(name) and 0 < len(data) <= LIMIT)
    with zipfile.ZipFile(io.BytesIO(data)) as z:
        check(sorted(z.namelist()) == ["take.json", "take.wav"])
        check(sum(item.file_size for item in z.infolist()) <= LIMIT)
        raw = z.read("take.wav")
        meta = json.loads(z.read("take.json").decode("utf-8"))
    check(meta["schema"] == 1 and meta["id"] == name[:-4])
    check(str(uuid.UUID(meta["session"])) == meta["session"])
    check(all(type(meta[k]) is int and meta[k] >= 0 for k in (
        "index", "samples", "rate", "created", "words", "chars", "wer0", "cer0", "wer1", "cer1")))
    check(1 <= meta["index"] <= 10 and meta["domain"] == ("courant" if meta["index"] % 2 else "medical"))
    check(all(isinstance(meta[k], str) for k in ("prompt", "version", "baseline", "balanced")))
    check(meta["prompt"] and meta["words"] and meta["chars"] and type(meta["review"]) is bool)
    check(0 < meta["samples"] <= 12 * 16000 and meta["rate"] == 16000)
    with wave.open(io.BytesIO(raw), "rb") as wav:
        check(wav.getparams()[:5] == (1, 2, 16000, meta["samples"], "NONE"))
        check(len(wav.readframes(meta["samples"])) == 2 * meta["samples"])
    return {k: meta[k] for k in ("session", "id", "index", "domain", "created", "version",
            "samples", "words", "chars", "wer0", "cer0", "wer1", "cer1", "review")} | {
                "sha256": sha(data), "wavSha256": sha(raw)}


def store(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    check(not path.is_symlink() and not path.parent.is_symlink())
    try:
        with path.open("xb") as f:
            f.write(data)
            f.flush()
            os.fsync(f.fileno())
    except FileExistsError:
        pass
    check(path.stat().st_size == len(data) and sha(path.read_bytes()) == sha(data))


def adb(exe, *cmd):
    return subprocess.run([exe, *cmd], check=True, stdout=subprocess.PIPE,
                          stderr=subprocess.PIPE, timeout=30).stdout


def download(opts, serial, folder):
    def device(*args):
        return adb(opts.adb, "-s", serial, *args)
    # Aucun nom fourni par le téléphone n'est réinjecté dans une commande sans validation.
    listing = device("shell", f'if [ -d {REMOTE} ]; then cd {REMOTE} || exit 1; '
                     'for z in *.zip; do [ -f "$z" ] && [ ! -L "$z" ] || continue; '
                     'sha256sum "$z" || exit 1; done; fi')
    total = added = 0
    for line in listing.decode("ascii").splitlines():
        expected, name = line.split()
        check(ARCHIVE.fullmatch(name) and re.fullmatch(r"[a-f0-9]{64}", expected))
        target = opts.out / folder / name
        if target.exists():
            check(not target.is_symlink() and target.stat().st_size <= LIMIT)
            check(sha(target.read_bytes()) == expected)
        else:
            data = device("exec-out", "cat", REMOTE + "/" + name)
            check(sha(data) == expected)
            validate(name, data)
            store(target, data)
            added += 1
        total += 1
    print(f"{folder} · {total} ZIP vérifiés par SHA-256 dont {added} nouveaux")


def sync(opts):
    selected = 0
    available = [row.split()[0] for row in adb(opts.adb, "devices").decode().splitlines()
                 if re.fullmatch(r"[A-Za-z0-9_.-]+\s+device", row)]
    for serial in available:
        if opts.serial and serial not in opts.serial:
            continue
        model = adb(opts.adb, "-s", serial, "shell", "getprop", "ro.product.model").decode().strip()
        if model not in MODELS and not opts.serial:
            continue
        download(opts, serial, MODELS.get(model, "USB-" + sha(serial.encode())[:10]))
        selected += 1
    if not selected or (opts.serial and set(opts.serial) - set(available)):
        raise RuntimeError("Appareil indisponible")


def report(out):
    sessions = defaultdict(list)
    entries = []
    for path in sorted(out.glob("*/*.zip")):
        if not ARCHIVE.fullmatch(path.name):
            continue
        check(not path.parent.is_symlink() and not path.is_symlink() and path.stat().st_size <= LIMIT)
        row = validate(path.name, path.read_bytes())
        row["archive"] = path.relative_to(out).as_posix()
        sessions[path.parent.name, row["session"]].append(row)
        entries.append(row)
    if not entries:
        print("Aucune lecture archivée.")
        return
    content = "".join(json.dumps(r, sort_keys=True) + "\n" for r in entries).encode()
    store(out / ("manifeste-" + sha(content)[:16] + ".jsonl"), content)
    counts = defaultdict(int)
    for (device, _), rows in sorted(sessions.items(), key=lambda pair: min(x["created"] for x in pair[1])):
        # Conserver les reprises, compter seulement la première prise de chaque phrase.
        first = {}
        for r in sorted(rows, key=lambda x: (x["created"], x["id"])):
            first.setdefault(r["index"], r)
        counts[device] += 1
        print(f"{device} · série {counts[device]} · {len(first)}/10 phrases, {len(rows)} prises archivées")
        for domain in ("courant", "medical", "total"):
            part = [r for r in first.values() if domain == "total" or r["domain"] == domain]
            if not part:
                continue
            for idx, label in enumerate(("0.6.8", "Équilibré")):
                def total(key):
                    return sum(x[key] for x in part)
                w, c = total("words"), total("chars")
                we, ce = total(f"wer{idx}"), total(f"cer{idx}")
                exact = sum(x[f"wer{idx}"] == 0 for x in part)
                print(f"  {domain} · {label} · WER {we}/{w} ({we/w:.2%}) · CER {ce}/{c} ({ce/c:.2%})"
                      f" · phrases exactes {exact}/{len(part)}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sdk = Path(os.getenv("ANDROID_HOME") or os.getenv("LOCALAPPDATA", "") + "/Android/Sdk")
    parser.add_argument("--adb", default=shutil.which("adb") or str(sdk / "platform-tools/adb.exe"))
    parser.add_argument("--out", type=Path, default=Path("D:/Codex/MediDicte/Voix-tests"))
    parser.add_argument("--serial", action="append", help="Numéro de série USB, option répétable")
    parser.add_argument("--bilan", action="store_true", help="Analyser les copies locales sans ADB")
    opts = parser.parse_args()
    if not opts.bilan:
        sync(opts)
    report(opts.out)


if __name__ == "__main__":
    try:
        main()
    except Exception as e:
        sys.exit(f"Contrôle interrompu ({type(e).__name__}). Vérifie la connexion USB et les archives. Aucun écrasement.")
