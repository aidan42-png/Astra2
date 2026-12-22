#include <jni.h>
#include <string>
#include <vector>
#include <cstring>
#include "llama.h"
static llama_model* model=nullptr;
static llama_context* ctx=nullptr;
extern "C" JNIEXPORT jboolean JNICALL Java_ai_astra_app_NativeLlama_load(JNIEnv* env,jobject,jstring path) {
 const char* p=env->GetStringUTFChars(path,nullptr);
 llama_model_params mp=llama_model_default_params(); mp.n_gpu_layers=0;
 model=llama_model_load_from_file(p,mp); env->ReleaseStringUTFChars(path,p);
 if(!model) return JNI_FALSE;
 llama_context_params cp=llama_context_default_params(); cp.n_ctx=2048; cp.n_batch=256; cp.n_threads=4; cp.n_threads_batch=4;
 ctx=llama_init_from_model(model,cp); return ctx?JNI_TRUE:JNI_FALSE;
}
extern "C" JNIEXPORT jstring JNICALL Java_ai_astra_app_NativeLlama_generate(JNIEnv* env,jobject,jstring prompt,jint maxTokens) {
 if(!ctx||!model) return env->NewStringUTF("Load a model first.");
 const char* p=env->GetStringUTFChars(prompt,nullptr);
 const llama_vocab* vocab=llama_model_get_vocab(model);
 int n=llama_tokenize(vocab,p,(int)strlen(p),nullptr,0,true,true); if(n>=0)n=-n;
 std::vector<llama_token> toks((size_t)n);
 n=llama_tokenize(vocab,p,(int)strlen(p),toks.data(),(int)toks.size(),true,true);
 env->ReleaseStringUTFChars(prompt,p);
 if(n<=0) return env->NewStringUTF("Could not tokenize prompt.");
 llama_memory_clear(llama_get_memory(ctx),true);
 llama_batch batch=llama_batch_init(n,0,1);
 for(int i=0;i<n;i++){batch.token[i]=toks[i];batch.pos[i]=i;batch.n_seq_id[i]=1;batch.seq_id[i][0]=0;batch.logits[i]=(i==n-1);}
 batch.n_tokens=n;
 if(llama_decode(ctx,batch)!=0){llama_batch_free(batch);return env->NewStringUTF("Prompt evaluation failed.");}
 std::string out; llama_sampler* sampler=llama_sampler_chain_init(llama_sampler_chain_default_params());
 llama_sampler_chain_add(sampler,llama_sampler_init_temp(0.7f)); llama_sampler_chain_add(sampler,llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
 for(int i=0;i<maxTokens;i++){auto t=llama_sampler_sample(sampler,ctx,-1);if(llama_vocab_is_eog(vocab,t))break;char buf[256];int len=llama_token_to_piece(vocab,t,buf,sizeof(buf),0,true);if(len>0)out.append(buf,len);llama_batch_free(batch);batch=llama_batch_init(1,0,1);batch.token[0]=t;batch.pos[0]=n+i;batch.n_seq_id[0]=1;batch.seq_id[0][0]=0;batch.logits[0]=true;batch.n_tokens=1;if(llama_decode(ctx,batch)!=0)break;}
 llama_batch_free(batch);llama_sampler_free(sampler);return env->NewStringUTF(out.c_str());
}
