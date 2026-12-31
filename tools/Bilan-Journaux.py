"""Statistiques locales des exports JSONL MédiDicte. Python 3, bibliothèque standard.

Exécuter avec un unique argument, le dossier des lots. Ne modifie aucun fichier.
La sortie JSON ne contient que des compteurs et des indications fixes.
"""

import datetime
import json
import os
import re
import stat
import sys
import time
from collections import namedtuple


NAME = re.compile(r"MediDicte-([0-9a-f]{12})-([0-9]{8})-[0-9a-f]{12}\.jsonl")
WEEK = 7 * 24 * 60 * 60 * 1000
MAX_FILE = 16 * 1024 * 1024
KINDS = {"gesture", "gesture_result", "gesture_outcome", "voice_insert", "voice_edit"}
OUTCOMES = {
    "confirmed": "confirmed",
    "no_correction_observed": "noCorrectionObserved",
    "suggestion": "suggestionCorrections",
    "manual": "otherEdits",
    "glide": "otherEdits",
    "dictation": "otherEdits",
    "deleted": "deleted",
}
PERSONAL = {
    "confirmed": "personalizedConfirmed",
    "suggestionCorrections": "personalizedSuggestionCorrections",
    "otherEdits": "personalizedOtherEdits",
}
RESULTS = {"inserted": "inserted", "no_match": "noMatch", "cancelled": "cancelled"}
Meta = namedtuple("Meta", "token kind when status personal")


def counters():
    return dict.fromkeys((
        "events", "gestures", "inserted", "noMatch", "cancelled", "otherFailures",
        "pending", "confirmed", "noCorrectionObserved", "suggestionCorrections",
        "otherEdits", "deleted", "unknown", "voiceEdits", "personalized",
        "personalizedConfirmed", "personalizedSuggestionCorrections",
        "personalizedOtherEdits",
    ), 0)


def reject(*unused):
    raise ValueError()


def unique_fields(pairs):
    obj = dict(pairs)
    if len(obj) != len(pairs):
        reject()
    return obj


def parse(line, source):
    data = json.loads(line.decode("utf-8"), object_pairs_hook=unique_fields,
                      parse_constant=reject)
    if (type(data) is not dict or type(data.get("v")) is not int
            or data["v"] != 1 or data.get("source") != source):
        reject()
    seq, token, when = data["seq"], data["id"], data["time"]
    kind, status = data["type"], data.get("status", "")
    personal = data.get("personalized", False)
    if (type(seq) is not int or not 0 < seq < 2**63
            or type(when) is not int or not 0 < when < 2**63
            or type(token) is not str or not 0 < len(token) <= 80
            or type(kind) is not str or kind not in KINDS
            or type(status) is not str or len(status) > 80
            or type(personal) is not bool):
        reject()
    # Never retain gesture geometry, choices, app text, words or context.
    return (source, seq), Meta(token, kind, when, status, personal)


def is_link(info):
    return (stat.S_ISLNK(info.st_mode)
            or bool(getattr(info, "st_file_attributes", 0) & 0x400))


def read_lot(entry, source, check):
    info = entry.stat(follow_symlinks=False)
    if (is_link(info) or not stat.S_ISREG(info.st_mode)
            or not 0 < info.st_size <= MAX_FILE):
        reject()
    # Read a bounded snapshot. An incomplete Drive sync can be retried on the next run.
    fd = os.open(entry.path, os.O_RDONLY | getattr(os, "O_NOFOLLOW", 0)
                 | getattr(os, "O_BINARY", 0))
    with os.fdopen(fd, "rb") as stream:
        if not stat.S_ISREG(os.fstat(stream.fileno()).st_mode):
            reject()
        raw = stream.read(MAX_FILE + 1)
    if len(raw) != info.st_size:
        reject()
    for line in raw.splitlines():
        try:
            row = parse(line, source)
        except (ValueError, KeyError, TypeError, RecursionError, OverflowError):
            check["lignesInvalides"] += 1
            continue
        yield row


def collect(directory, now, check):
    # A full export and daily batches can contain the same sequence numbers.
    # Contradictory metadata for one sequence makes it unusable, in either order.
    events = {}
    if not directory or is_link(os.lstat(directory)):
        reject()
    with os.scandir(directory) as entries:
        for entry in entries:
            match = NAME.fullmatch(entry.name)
            if not match:
                continue
            try:
                datetime.datetime.strptime(match[2], "%Y%m%d")
                for key, event in read_lot(entry, match[1], check):
                    if event.when > now:
                        check["lignesFutures"] += 1
                    elif key not in events:
                        events[key] = event
                    elif events[key] == event:
                        check["doublons"] += 1
                    elif events[key] is not None:
                        events[key] = None
                        check["conflits"] += 1
                check["lotsLus"] += 1
            except (OSError, ValueError, OverflowError):
                check["lotsIgnores"] += 1
    return events


def count_gesture(stats, group):
    stats["gestures"] += 1
    result = group.get("gesture_result")
    if result is None:
        stats["pending"] += 1
        return
    outcome = RESULTS.get(result.status, "otherFailures")
    stats[outcome] += 1
    if outcome != "inserted":
        return
    edit = group.get("gesture_outcome")
    state = OUTCOMES.get(edit.status, "unknown") if edit else "unknown"
    stats[state] += 1
    if result.personal:
        stats["personalized"] += 1
        if state in PERSONAL:
            stats[PERSONAL[state]] += 1


def report(directory, now):
    check = dict.fromkeys(("lotsLus", "lotsIgnores", "lignesInvalides", "lignesFutures",
                           "doublons", "conflits", "suivisSansGeste"), 0)
    events = collect(directory, now, check)
    total, week = counters(), counters()
    since = now - WEEK
    groups = {}
    for key in sorted(events):
        row = events[key]
        if row is None:
            continue
        total["events"] += 1
        if row.when >= since:
            week["events"] += 1
        # A given token may have several outcomes, even in later batches.
        # Sort by source and sequence, never by file order or wall clock.
        if row.kind != "voice_insert":
            groups.setdefault((key[0], row.token), {})[row.kind] = row
    for group in groups.values():
        voice = group.get("voice_edit")
        if voice and voice.status not in ("", "unknown", "ambiguous"):
            total["voiceEdits"] += 1
            if voice.when >= since:
                week["voiceEdits"] += 1
        if "gesture" in group:
            count_gesture(total, group)
            if group["gesture"].when >= since:
                count_gesture(week, group)
        elif "gesture_result" in group or "gesture_outcome" in group:
            check["suivisSansGeste"] += 1
    status = "ok" if total["events"] else "vide"
    if any(n for k, n in check.items() if k not in ("doublons", "lotsLus")):
        status = "partiel"
    return {
        "etat": status,
        "semaine": week,
        "cumul": total,
        "controle": check,
        "lecture": [
            "La semaine couvre les 168 dernières heures. Chaque geste est rattaché à son début et conserve son dernier statut connu.",
            "Les événements sont datés individuellement. Les retouches vocales comptent les mots distincts selon leur dernière modification observée.",
            "confirmed indique une validation explicite. noCorrectionObserved ne prouve pas une réussite.",
            "suggestionCorrections compte les alternatives choisies. otherEdits regroupe les autres retouches, qui peuvent être volontaires.",
            "noMatch compte les gestes sans proposition. Annulations, autres échecs et résultats en attente restent séparés.",
            "personalized indique un reclassement appliqué. Ces compteurs ne mesurent pas son gain de précision.",
        ],
    }


def main():
    # Never echo command-line arguments, filenames, parser messages or untrusted values.
    try:
        if len(sys.argv) != 2:
            reject()
        summary = report(sys.argv[1], int(time.time() * 1000))
        text = json.dumps(summary, ensure_ascii=True, separators=(",", ":"))
        code = 0
    except Exception:
        text, code = '{"etat":"indisponible"}', 1
    print(text)
    return code


if __name__ == "__main__":
    sys.exit(main())
