# usage: tts.py engine(piper|super) lang in.tsv outdir [sid]
import sys,os,subprocess,time,glob,re
from multiprocessing import Pool
E,LG,I,O=sys.argv[1:5]; SID=int(sys.argv[5]) if len(sys.argv)>5 else 0
B=os.path.dirname(os.path.dirname(os.path.abspath(__file__)))+'/dl/tts/x'
def init():
    global tts,np,so
    import sherpa_onnx as so, numpy as np
    if E=='piper':
        M=B+'/vits-piper-vi_VN-vais1000-medium'
        mc=so.OfflineTtsModelConfig(vits=so.OfflineTtsVitsModelConfig(model=glob.glob(M+'/*.onnx')[0],tokens=M+'/tokens.txt',data_dir=M+'/espeak-ng-data'),num_threads=1)
    else:
        M=os.environ.get('SM') or glob.glob(B+'/*supertonic-3*')[0]
        mc=so.OfflineTtsModelConfig(supertonic=so.OfflineTtsSupertonicModelConfig(duration_predictor=M+'/duration_predictor.int8.onnx',text_encoder=M+'/text_encoder.int8.onnx',vector_estimator=M+'/vector_estimator.int8.onnx',vocoder=M+'/vocoder.int8.onnx',tts_json=M+'/tts.json',unicode_indexer=M+'/unicode_indexer.bin',voice_style=M+'/voice.bin'),num_threads=1)
    tts=so.OfflineTts(so.OfflineTtsConfig(model=mc))
def one(r):
    i,t=r; p=f'{O}/{i[:3]}/{i}.ogg'; os.makedirs(f'{O}/{i[:3]}',exist_ok=True)
    try:
        if E=='piper': a=tts.generate(t,sid=0,speed=0.95)
        else:
            g=so.GenerationConfig(); g.sid=SID; g.num_steps=int(os.environ.get('STEPS','5')); g.speed=float(os.environ.get("SPEED","1.0")); g.extra={'lang':LG}
            a=tts.generate(t,g)
        s=np.array(a.samples,dtype='float32')
        if len(s)<a.sample_rate*0.25: return i,0,'short'
        s=s/max(1e-6,abs(s).max())*0.89
        s=s if E=='piper' else s; subprocess.run(['ffmpeg','-v','error','-y','-f','f32le','-ar',str(a.sample_rate),'-ac','1','-i','-','-af','silenceremove=start_periods=1:start_threshold=-50dB,apad=pad_dur=0.1','-ar','24000','-c:a','libopus','-application','voip','-b:a','16k','-vbr','on','-map_metadata','-1',p+'.tmp.ogg'],input=s.tobytes(),check=True); os.replace(p+'.tmp.ogg',p)
        return i,round(len(s)/a.sample_rate,2),''
    except Exception as e: return i,0,repr(e)
if __name__=='__main__':
    os.makedirs(O,exist_ok=True)
    R=[l.rstrip('\n').split('\t') for l in open(I)]
    R=[r for r in R if not os.path.exists(f'{O}/{r[0][:3]}/{r[0]}.ogg')]
    t=time.time(); bad=0
    with Pool(int(os.environ.get('N','4')),init) as p, open(f'{O}.durations.tsv','a') as d:
        for n,(i,s,e) in enumerate(p.imap_unordered(one,R,chunksize=8),1):
            if e: bad+=1; print('ERR',i,e,flush=True)
            else: d.write(f'{i}\t{s}\n'); d.flush()
            if n%1000==0: print(n,round(time.time()-t),flush=True)
    print('done',len(R),'bad',bad,'sec',round(time.time()-t))
