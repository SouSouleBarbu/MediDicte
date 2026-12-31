// MédiDicte 0.4.0 • private, non-commercial evaluation. Only the single Glide executor calls JNI.
#include <jni.h>
#include <swipekb/swipe_engine.hpp>
#include <algorithm>
#include <cmath>
#include <fstream>
#include <memory>
#include <string>
#include <unordered_map>
#include <unordered_set>
#include <vector>
using namespace swipekb;
using namespace std;
namespace {
using Words=unordered_set<string>;
struct Gram { int count, total; };
struct Option {string word; double score;};
struct Decoder {
    SwipeEngine engine;
    unique_ptr<GeoDecoder> geo;
    Words drug, clinical;
    unordered_map<string,Gram> grams;
    bool init(const string &dir) {
        vector<SwipeKey> keys;
        const string rows[]={"azertyuiop","qsdfghjklm","wxcvbn"};
        for (int r=0;r<3;r++) for (int i=0;i<int(rows[r].size());i++)
            keys.push_back({char32_t(rows[r][i]),(48.f+108*i+(r==2?162:0))/1068.f,
                (69.f+161*r)/460.f,48.f/1068,69.f/460});
        engine.setLayout(SwipeLayout(move(keys)));
        if (!engine.loadWords(dir+"/lex.tsv") || !engine.ready() || !engine.loadModel(dir+"/tuned.bin")) return false;
        geo=make_unique<GeoDecoder>(engine.lexicon(),engine.layout());
        auto load=[&](Words &set,string name){ifstream file(dir+"/"+name);string word;while(file>>word)set.insert(word);};
        load(drug,"drugs.txt");load(clinical,"clinical.txt");
        ifstream file(dir+"/grams.tsv"); string x,y,w; int n,f;
        while(file>>x>>y>>w>>n>>f) grams[x+" "+y+" "+w]={n,f};
        return grams.size()==111299 && drug.size()==2670 && clinical.size()==23372;
    }
    double weight(const string& key) const {
        auto it=grams.find(key);if(it==grams.end())return 0.;
        auto [n,f]=it->second;
        return min(5.,log1p(2500.*n/(f+90))*n/(n+2.));
    }
    string predict(vector<SwipePoint> &path,string x,string y,const string& spoken) {
        const auto net=engine.decode(path,460.f/1068.f,20);
        const auto shape=geo->decode(path,460.f/1068.f,3,engine.params.shape);
        static const Words rx={"traitement par","actuellement sous","prescription de","prise de","administration de","traité par","traitée par","mise sous","mis sous","recevant du","sous traitement","association de","posologie de"};
        static const Words symptoms={"présente une","on retrouve","apparition de","recherche de","faveur de","présence de","absence de","bilan de","présentait une","apparition d'une","pour une","diagnostic de","un tableau","une suspicion"};
        const string xy=x+" "+y;
        bool context=y!="-",pharma=rx.count(xy),clinic=symptoms.count(xy);
        vector<Option> candidates;
        auto add=[&](string w,double score,bool geometric) {
            if(any_of(candidates.begin(),candidates.end(),[&](const Option& k){return k.word==w;}))return;
            double bonus=0;
            if(context){
                if(pharma && drug.count(w))bonus+=8.;
                if(clinic && clinical.count(w))bonus+=3.;
                bonus+=min(6.,.76*weight("- "+y+" "+w)+.85*weight(xy+" "+w));
                if(!spoken.empty()&&spoken.find(" "+w+" ")!=string::npos)bonus+=3.8;
            }
            if(!geometric || bonus>0)candidates.push_back({w,score+min(10.,bonus)});
        };
        for(auto &c:net)add(string(engine.lexicon().text(c.word)),c.score-net.front().score,false);
        for(size_t i=0;i<shape.size();i++)add(string(engine.lexicon().text(shape[i].word)),-4.5-2*i,true);
        stable_sort(candidates.begin(),candidates.end(),[](auto& l,auto&r){return l.score>r.score;});
        vector<string> result;
        auto append=[&](string w){if(result.size()<3&&find(result.begin(),result.end(),w)==result.end())result.push_back(w);};
        for(size_t i=0;i<min(size_t(2),candidates.size());i++)append(candidates[i].word);
        string geometric=shape.empty()?"":string(engine.lexicon().text(shape[0].word));
        if(!geometric.empty())append(geometric);
        for(auto& c:candidates)append(c.word);
        for(auto& c:shape)append(string(engine.lexicon().text(c.word)));
        if(result.empty())return "";
        bool risk=result[0]!=geometric||(candidates.size()>1&&candidates[0].score-candidates[1].score<1.);
        string out=risk?"1":"0"; for(auto& w:result)out+="\t"+w;
        return out;
    }
};
unique_ptr<Decoder> shared;
string str(JNIEnv* env,jstring s) {
    if(!s)return "";
    const char* p=env->GetStringUTFChars(s,nullptr);if(!p)return "";
    string out(p);env->ReleaseStringUTFChars(s,p);return out;
}
}
extern "C" JNIEXPORT jboolean JNICALL Java_org_diclair_ime_Glide_load(JNIEnv* e,jclass,jstring dir){
    try{
        if(shared)return true;
        auto d=make_unique<Decoder>();if(!d->init(str(e,dir)))return false;shared=move(d);return true;
    } catch(...) {return false;}
}
extern "C" JNIEXPORT jstring JNICALL Java_org_diclair_ime_Glide_recognize(JNIEnv* e,jclass,jfloatArray coords,jstring a,jstring b,jstring voice,jboolean calibrated) {
    try{
        if(!shared||!coords)return nullptr;
        int n=e->GetArrayLength(coords);if(n<9||n>15000||n%3)return nullptr;
        vector<float> p(n); e->GetFloatArrayRegion(coords,0,n,p.data());
        vector<SwipePoint> path;path.reserve(n/3);
        for(int i=0;i<n;i+=3){
            SwipePoint u{};
            u.x=(p[i]+0.f)/1068.f;
            u.y=(p[i+1]-0.f)/460.f;
            u.t=p[i+2];path.push_back(u);
        }
        auto s=shared->predict(path,str(e,a),str(e,b),str(e,voice));return e->NewStringUTF(s.c_str());
    }catch(...){return nullptr;}
}
