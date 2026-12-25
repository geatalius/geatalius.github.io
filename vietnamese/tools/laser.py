import pickle,zipfile,io,sys,json,numpy as np,onnx,onnxruntime as ort,sentencepiece as sp,time
from onnx import helper as H,TensorProto as T,numpy_helper as nh
def load(p):
    f=open(p,'rb'); z=zipfile.is_zipfile(p)
    DT={'FloatStorage':'<f4','LongStorage':'<i8','HalfStorage':'<f2','IntStorage':'<i4'}; late=[]
    class U(pickle.Unpickler):
        def find_class(s,m,n):
            if n=='OrderedDict': import collections; return collections.OrderedDict
            if n=='_rebuild_tensor_v2': return lambda st,off,size,stride,*a:('T',st,off,size,stride)
            if n=='_rebuild_parameter': return lambda d,*a:d
            if n.endswith('Storage'): return n
            if n=='Namespace': return type('N',(),{})
            raise pickle.UnpicklingError(m+'.'+n)
        def persistent_load(s,x): return ('S',x[1] if isinstance(x[1],str) else str(x[1]),x[2],x[4])
    if z:
        Z=zipfile.ZipFile(p); r=[n for n in Z.namelist() if n.endswith('data.pkl')][0][:-8]
        o=U(io.BytesIO(Z.read(r+'data.pkl'))).load(); get=lambda s:np.frombuffer(Z.read(r+'data/'+s[2]),DT[s[1]])
    else:
        for _ in range(3): U(f).load()
        o=U(f).load(); keys=U(f).load(); S={}
        meta={}
        def walk(x):
            if isinstance(x,tuple) and x and x[0]=='T': meta[x[1][2]]=x[1][1]
            elif isinstance(x,dict): [walk(v) for v in x.values()]
        walk(o)
        for k in keys:
            n=int.from_bytes(f.read(8),'little'); d=np.dtype(DT[meta.get(k,'FloatStorage')]); S[k]=np.frombuffer(f.read(n*d.itemsize),d)
        get=lambda s:S[s[2]]
    def fix(x):
        if isinstance(x,tuple) and x and x[0]=='T':
            a=get(x[1]); return np.lib.stride_tricks.as_strided(a[x[2]:],x[3],[i*a.itemsize for i in x[4]]).copy()
        return {k:fix(v) for k,v in x.items()} if isinstance(x,dict) else x
    return fix(o)
m=load('laser/laser2.pt'); print({k:(v if not isinstance(v,dict) else len(v)) for k,v in m.items()})
P=m['params']; W=m['model']; L=P['num_layers']; h=P['hidden_size']
init=[nh.from_array(W['embed_tokens.weight'].astype('f4'),'E')]; nodes=[H.make_node('Gather',['E','x'],['e']),H.make_node('Transpose',['e'],['h0'],perm=[1,0,2])]
def g(M):  # torch ifgo -> onnx iofc
    i,f,c,o=np.split(M,4); return np.concatenate([i,o,f,c])
init+= [nh.from_array(np.array([0,0,-1]),'rs')]
for l in range(L):
    w=[];r=[];b=[]
    for s in('','_reverse'):
        k=lambda n:W[f'lstm.{n}_l{l}{s}'].astype('f4')
        w.append(g(k('weight_ih'))); r.append(g(k('weight_hh'))); b.append(np.concatenate([g(k('bias_ih')),g(k('bias_hh'))]))
    init+=[nh.from_array(np.stack(a),n+str(l)) for a,n in((w,'W'),(r,'R'),(b,'B'))]
    nodes+=[H.make_node('LSTM',[f'h{l}',f'W{l}',f'R{l}',f'B{l}','len'],[f'y{l}'],hidden_size=h,direction='bidirectional'),H.make_node('Transpose',[f'y{l}'],[f't{l}'],perm=[0,2,1,3]),H.make_node('Reshape',[f't{l}','rs'],[f'h{l+1}'])]
gr=H.make_graph(nodes,'l',[H.make_tensor_value_info('x',T.INT64,['b','t']),H.make_tensor_value_info('len',T.INT32,['b'])],[H.make_tensor_value_info(f'h{L}',T.FLOAT,['t','b',2*h])],init)
o=ort.SessionOptions(); o.intra_op_num_threads=2
S=ort.InferenceSession(H.make_model(gr,opset_imports=[H.make_opsetid('',13)],ir_version=8).SerializeToString(),o)
tok=sp.SentencePieceProcessor(); tok.load('laser/laser2.spm'); D=m['dictionary']; unk=D.get('<unk>',3); eos=D.get('</s>',2); pad=D.get('<pad>',1)
def emb(X,bs=64):
    I=[[D.get(t,unk) for t in tok.encode_as_pieces(x.lower())]+[eos] for x in X]; od=np.argsort([len(i) for i in I]); R=np.zeros((len(X),2*h),'f4')
    for a in range(0,len(X),bs):
        q=od[a:a+bs]; n=max(len(I[i]) for i in q); x=np.full((len(q),n),pad); ln=np.array([len(I[i]) for i in q],'i4')
        for j,i in enumerate(q): x[j,:ln[j]]=I[i]
        y=S.run(None,{'x':x.astype('i8'),'len':ln})[0]; mk=np.arange(n)[:,None]>=ln[None]; y[mk]=-np.inf; R[q]=y.max(0)
    return R/np.linalg.norm(R,axis=1,keepdims=True)
if __name__=='__main__':
    s=json.load(open('final.json')); 
    if len(sys.argv)>1: s=s[::int(sys.argv[1])]
    t=time.time(); v,k=emb([o['vi'] for o in s]),emb([o['ko'] for o in s]); print('sec',time.time()-t)
    sim=v@k.T; d=sim.diagonal().copy(); print('mean pair',d.mean(),'mean other',sim.mean()); 
    kv=np.sort(sim,1)[:,-5:].mean(1); kk=np.sort(sim,0)[-5:].mean(0); mar=2*d/(kv+kk); print('top1 acc',(sim.argmax(1)==np.arange(len(s))).mean())
    np.savez('laser/score.npz',id=[int(o['id']) for o in s],cos=d,margin=mar)
