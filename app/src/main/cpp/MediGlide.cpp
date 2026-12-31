// MédiDicte. Both calibrated and uncalibrated engines are serialized by the Glide worker.
#include <jni.h>
#include <swipekb/swipe_engine.hpp>
#include <algorithm>
#include <cmath>
#include <iomanip>
#include <memory>
#include <sstream>
#include <string>
#include <vector>

using namespace swipekb;
namespace {
struct Decoder {
    SwipeEngine engine;
    std::unique_ptr<GeoDecoder> geo;

    bool init(const std::string& dir, const char* model) {
        std::vector<SwipeKey> keys;
        const std::string rows[] = {"azertyuiop", "qsdfghjklm", "wxcvbn"};
        for (int r = 0; r < 3; ++r) {
            for (int i = 0; i < int(rows[r].size()); ++i) {
                keys.push_back({char32_t(rows[r][i]), (48.f + 108*i + (r==2 ? 162 : 0))/1068.f,
                    (69.f + 161*r)/460.f, 48.f/1068, 69.f/460});
            }
        }
        engine.setLayout(SwipeLayout(std::move(keys)));
        if (!engine.loadWords(dir + "/lex.tsv") || !engine.ready()
            || engine.lexicon().wordCount() != 147950 || !engine.loadModel(dir + "/" + model)) return false;
        geo = std::make_unique<GeoDecoder>(engine.lexicon(), engine.layout());
        return true;
    }

    std::string predict(const std::vector<SwipePoint>& path, bool reference) {
        constexpr float aspect = 460.f/1068.f;
        const auto net = engine.decode(path, aspect, 20);
        const auto shape = geo->decode(path, aspect, 3, engine.params.shape);

        // A second network is consulted only for a close call. Here we only need
        // membership in the original two neural words plus the best geometric word.
        std::ostringstream stream;
        stream.imbue(std::locale::classic());
        if (reference) {
            for (size_t i = 0; i < std::min<size_t>(2,net.size()); ++i)
                stream << engine.lexicon().text(net[i].word) << ' ';
            if (!shape.empty()) stream << engine.lexicon().text(shape[0].word);
        } else {
            // Preserve the scoring precision and order of the validated ARM64 decoder.
            stream << std::setprecision(7) << net.size() << ' ' << shape.size();
            for (const auto& c : net) stream << ' ' << engine.lexicon().text(c.word) << ' ' << c.score - net.front().score;
            for (const auto& c : shape) stream << ' ' << engine.lexicon().text(c.word) << ' ' << c.score - shape.front().score;
        }
        return stream.str();
    }
};
std::unique_ptr<Decoder> personal, general;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_org_diclair_ime_Glide_load(JNIEnv* env, jclass, jstring folder) {
    if (!folder) return false;
    try {
        if (personal && general) return true;
        const char* chars = env->GetStringUTFChars(folder, nullptr);
        if (!chars) return false;
        std::string dir(chars);
        env->ReleaseStringUTFChars(folder, chars);
        auto p = std::make_unique<Decoder>(), g = std::make_unique<Decoder>();
        if (!p->init(dir, "model100.bin") || !g->init(dir, "libre.bin")) return false;
        personal = std::move(p);
        general = std::move(g);
        return true;
    } catch (...) { return false; }
}

extern "C" JNIEXPORT jstring JNICALL
Java_org_diclair_ime_Glide_candidates(JNIEnv* env, jclass, jdoubleArray coords, jboolean reference) {
    if (!personal || !general || !coords) return nullptr;
    try {
        int n = env->GetArrayLength(coords);
        if (n < 6 || n > 15000 || n % 3) return nullptr;
        std::vector<double> p(n);
        env->GetDoubleArrayRegion(coords, 0, n, p.data());
        if (env->ExceptionCheck()) return nullptr;
        std::vector<SwipePoint> path;
        path.reserve(n/3);
        for (int i = 0; i < n; i += 3) {
            if (!std::isfinite(p[i]) || !std::isfinite(p[i+1]) || !std::isfinite(p[i+2])) return nullptr;
            SwipePoint u{};
            u.x = float(p[i])/1068.f;
            u.y = float(p[i+1])/460.f;
            u.t = float(p[i+2]);
            path.push_back(u);
        }
        auto s = (reference ? general : personal)->predict(path, reference);
        return env->NewStringUTF(s.c_str());
    } catch (...) { return nullptr; }
}
