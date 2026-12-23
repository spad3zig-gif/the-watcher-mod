import sherpa_onnx,numpy as np,sys,os,json,time,subprocess
from kokoro_onnx import Kokoro
D='sherpa-onnx-pocket-tts-2026-01-26/'
def pocket(threads=1):
    c=sherpa_onnx.OfflineTtsConfig(model=sherpa_onnx.OfflineTtsModelConfig(pocket=sherpa_onnx.OfflineTtsPocketModelConfig(lm_flow=D+'lm_flow.onnx',lm_main=D+'lm_main.onnx',encoder=D+'encoder.onnx',decoder=D+'decoder.onnx',text_conditioner=D+'text_conditioner.onnx',vocab_json=D+'vocab.json',token_scores_json=D+'token_scores.json'),num_threads=threads,provider='cpu'))
    return sherpa_onnx.OfflineTts(c)
def say(t,text,ref,sr=24000,steps=4,temp=0.7,seed=1,speed=1.0):
    g=sherpa_onnx.GenerationConfig(); g.reference_audio=[float(x) for x in ref]; g.reference_sample_rate=sr; g.num_steps=steps; g.speed=speed; g.extra={'temperature':str(temp),'seed':str(seed)}
    a=t.generate(text,g); return np.asarray(a.samples,dtype=float),a.sample_rate
