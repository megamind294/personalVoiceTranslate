#include <climits>
#include "bpe.h"
#include "whisper.h"
#include "sentencepiece_processor.h"
#include "ctranslate2/translator.h"
#include <chrono>
#include <cmath>
#include <fstream>
#include <iostream>

using namespace std;
using namespace ctranslate2;
struct Direction {
    Bpe bpe;
    sentencepiece::SentencePieceProcessor tokenizer;
    Translator translator;
    explicit Direction(const string& path)
        : translator(path+"/model", Device::CPU, ComputeType::INT8) {
        if (!bpe.load(path+"/bpe.model") && !tokenizer.Load(path+"/sentencepiece.model").ok())
            throw runtime_error("Tokenizer unavailable");
    }
    string run(const string& text) {
        TranslationOptions options;
        options.beam_size = 2;
        options.return_scores = true;
        options.max_input_length = 0;
        auto pieces = bpe.enabled() ? bpe.encode(text) : tokenizer.EncodeAsPieces(text);
        auto output = translator.translate_batch({pieces}, options).at(0);
        if (output.output().size() >= options.max_decoding_length || output.output().empty())
            throw runtime_error("Translation incomplete");
        auto decoded=(bpe.enabled()?bpe.decode(output.output()):tokenizer.DecodePieces(output.output()));
        for(auto pos=decoded.find("▁");pos!=string::npos;pos=decoded.find("▁"))
            decoded.replace(pos,3," ");
        return to_string(output.score())+"\n"+decoded;
    }
};

struct Engine {
    Direction english, polish;
    unique_ptr<whisper_context, decltype(&whisper_free)> ctx;
    explicit Engine(const string& root)
        : english(root+"/en_pl"), polish(root+"/pl_en"), ctx(nullptr, whisper_free) {
        auto config = whisper_context_default_params();
        config.use_gpu = false;
        ctx.reset(whisper_init_from_file_with_params((root+"/speech.bin").c_str(),config));
        if (!ctx || !whisper_is_multilingual(ctx.get())) throw runtime_error("Invalid speech model");
    }
    string recognize(vector<float> samples, string lang, int threads) {
        float peak=0;
        for(float x:samples) peak=max(peak,abs(x));
        if(peak < .005f) return "";
        for(float& x:samples) x*=min(4.f,.94f/peak);
        samples.resize(max<size_t>(samples.size(),17600));
        auto p=whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
        p.print_progress=p.print_realtime=p.print_timestamps=p.print_special=false;
        p.no_context=true;
        p.suppress_nst=true;
        p.temperature_inc=0;
        p.greedy.best_of=1;
        p.n_threads=threads;
        auto w=ctx.get();
        float confidence=1;
        if(lang!="en" && lang!="pl"){
            vector<float> probs(whisper_lang_max_id()+1);
            if(whisper_pcm_to_mel(w,samples.data(),samples.size(),threads) ||
               whisper_lang_auto_detect(w,0,threads,probs.data())<0)
                throw runtime_error("Language detection failed");
            float en=probs[whisper_lang_id("en")], pl=probs[whisper_lang_id("pl")];
            if(abs(en-pl)>.08 || lang=="auto") lang=en>pl?"en":"pl";
            else lang=lang=="?en"?"en":"pl";
            confidence=lang=="en"?en:pl;
        }
        p.language=lang.c_str();
        if(whisper_full(w,p,samples.data(),samples.size())) throw runtime_error("Recognition failed");
        string result;
        float sum=0;
        int count=0;
        for(int i=0;i<whisper_full_n_segments(w);++i){
            if(whisper_full_get_segment_no_speech_prob(w,i)>.8f) continue;
            result+=whisper_full_get_segment_text(w,i);
            for(int j=0;j<whisper_full_n_tokens(w,i);++j){
                if(whisper_full_get_token_id(w,i,j)>=whisper_token_eot(w)) continue;
                sum+=whisper_full_get_token_p(w,i,j);
                ++count;
            }
        }
        if(!count || sum/count<.20) return "";
        return lang+"\n"+to_string(confidence)+"\n"+to_string(sum/count)+"\n"+result;
    }
    string translate(const string& input){
        return (input.substr(0,2)=="pl"?polish:english).run(input.substr(2));
    }
};

#ifdef __ANDROID__
#include <jni.h>
static unique_ptr<Engine> engine;
// All calls are serialized by the conversation worker. Use UTF-8 bytes for model text.
extern "C" JNIEXPORT jbyteArray JNICALL Java_pvt_app_Native_call(
    JNIEnv* env,jobject,jint op,jbyteArray data,jshortArray audio,jint threads){
    try{
        string arg(env->GetArrayLength(data),' ');
        env->GetByteArrayRegion(data,0,arg.size(),reinterpret_cast<jbyte*>(arg.data()));
        string out;
        if(op==0){engine.reset();engine=make_unique<Engine>(arg);}
        else if(op==3) engine.reset();
        else if(!engine) throw runtime_error("Not loaded");
        else if(op==1){
            vector<jshort> pcm(env->GetArrayLength(audio));
            env->GetShortArrayRegion(audio,0,pcm.size(),pcm.data());
            vector<float> samples;
            samples.reserve(pcm.size());
            for(auto x:pcm) samples.push_back(x/32768.f);
            out=engine->recognize(move(samples),arg,threads);
        } else out=engine->translate(arg);
        auto bytes=env->NewByteArray(out.size());
        if(bytes) env->SetByteArrayRegion(bytes,0,out.size(),reinterpret_cast<const jbyte*>(out.data()));
        return bytes;
    } catch(...){
        env->ThrowNew(env->FindClass("java/lang/IllegalStateException"),"Local inference failed");
        return nullptr;
    }
}
#else
int main(int argc,char** argv){
    Engine e(argv[1]);
    for(int i=2;i<argc;i++){
        ifstream file(argv[i],ios::binary);
        vector<float> pcm;
        int16_t sample;
        while(file.read(reinterpret_cast<char*>(&sample),2)) pcm.push_back(sample/32768.f);
        auto now=chrono::steady_clock::now;
        auto start=now();
        string result=e.recognize(move(pcm),"auto",3);
        auto mid=now();
        cout<<result<<endl;
        if(result.empty()) continue;
        auto pos=result.find('\n',result.find('\n',result.find('\n')+1)+1);
        cout<<e.translate(result.substr(0,2)+result.substr(pos+1))<<endl;
        cout<<"ms "<<chrono::duration_cast<chrono::milliseconds>(mid-start).count()<<" "
            <<chrono::duration_cast<chrono::milliseconds>(now()-mid).count()<<endl;
    }
}
#endif
