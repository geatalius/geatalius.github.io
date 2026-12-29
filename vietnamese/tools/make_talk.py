"""상황별 회화 원고(talk/NN.txt)를 문장 목록으로 펼친다.
형식: 난이도|베트남어|한국어[|최대 개수]   바꿔 넣을 자리는 [베=한;베=한] 또는 [@목록], 한국어에서는 [1], [2]
한국어 조사는 {을} {은} {이} {과} {로} {이에요} {이나} 로 쓰면 앞 글자에 맞춰진다."""
import re,sys,os,random,itertools,json,collections
D=os.path.join(os.path.dirname(os.path.abspath(__file__)),'..','talk')
J={'을':('을','를'),'은':('은','는'),'이':('이','가'),'과':('과','와'),'로':('으로','로'),'이에요':('이에요','예요'),'이나':('이나','나'),'이라':('이라','라'),'이랑':('이랑','랑')}
LV={'1':'초급','2':'중급','3':'고급'}
def josa(s):
    def f(m):
        c=ord(m[1])-0xAC00
        if not 0<=c<11172: raise ValueError('조사: '+s)
        b=c%28; k=J[m[2]]; return m[1]+(k[1] if not b or (m[2]=='로' and b==8) else k[0])
    while re.search(r'(.)\{(.+?)\}',s): s=re.sub(r'(.)\{(.+?)\}',f,s,count=1)
    return s
def lists():
    o={}
    p=D+'/lists.txt'
    if os.path.exists(p):
        for l in open(p):
            if l.strip(): k,v=l.rstrip('\n').split('|'); o[k]=[x.split('=') for x in v.split(';')]
    return o
def expand(vi,ko,cap,L,rnd):
    sl=re.findall(r'\[(.+?)\]',vi)
    if not sl: return [(vi,ko)]
    opt=[L[s[1:]] if s[0]=='@' else [x.split('=') for x in s.split(';')] for s in sl]
    for o in opt:
        for x in o:
            if len(x)!=2: raise ValueError(f'칸: {x} in {vi}')
    for n in range(1,len(opt)+1):
        if f'[{n}]' not in ko and any(x[1] for x in opt[n-1]): raise ValueError(f'[{n}] 없음: {ko}')
    c=list(itertools.product(*opt)); rnd.shuffle(c); cap=cap if cap is not None else (len(c) if len(opt)==1 else 70)
    pick=[]; use=collections.Counter()   # 모든 낱말이 고르게 나오게 고른다
    while c and len(pick)<cap:
        b=min(c,key=lambda t:sum(use[(i,x[0])] for i,x in enumerate(t))); c.remove(b); pick.append(b)
        for i,x in enumerate(b): use[(i,x[0])]+=1
    out=[]
    for t in pick:
        v=vi; k=ko
        for i,(s,x) in enumerate(zip(sl,t),1): v=v.replace('['+s+']',x[0],1); k=k.replace(f'[{i}]',x[1])
        out.append((v,k))
    return out
def tidy(s):
    s=re.sub(r'\s+',' ',s).strip(); s=re.sub(r' ([,.!?])',r'\1',s)
    return re.sub(r'(^|[.!?] )(\w)',lambda m:m[1]+m[2].upper(),s)
def build():
    L=lists(); rows=[]; seen={}; stat=[]; same=collections.Counter()
    for f in sorted(x for x in os.listdir(D) if re.fullmatch(r'\d\d\.txt',x)):
        T=''; by={'1':[], '2':[], '3':[]}; rnd=random.Random(int(f[:2])); uni=0
        for n,l in enumerate(open(D+'/'+f),1):
            l=l.rstrip('\n')
            if not l: continue
            if l[0]=='#': T=l[1:].strip(); continue
            try:
                p=l.split('|'); lv,vi,ko=p[:3]; cap=int(p[3]) if len(p)>3 else None
                e=expand(vi,ko,cap,L,rnd); uni+='[' not in vi; g=[]
                for v,k in e:
                    v=tidy(v); k=tidy(josa(k)); v+='' if v[-1] in '.!?"' else k[-1]
                    if re.search(r'[\[\]{}|=;\t]|\d',v+k): raise ValueError('남은 기호: '+v+k)
                    if v.lower() in seen or same[k]>1: continue   # 호칭만 다른 문장은 둘까지만
                    seen[v.lower()]=1; same[k]+=1; g.append((v,k))
                n_w=max((len(v.split()) for v,k in g),default=0)   # 긴 문장은 한 단계 올린다
                lv='3' if lv=='2' and n_w>=13 else '2' if lv=='1' and n_w>=11 else lv
                by[lv].append([(LV[lv],v,k,T) for v,k in g])
            except Exception as x: raise SystemExit(f'{f}:{n}: {x}')
        for lv,gs in by.items():
            # 직접 쓴 문장은 순서를 지키고, 낱말만 바꾼 문장은 그 사이에 흩어 같은 틀이 이어지지 않게 한다
            w=[]; 
            for gi,g in enumerate(gs):
                if len(g)==1: w.append((None,gi,g[0]))
            k=len(w); a=[((i+.5)/max(k,1),gi,x) for i,(_,gi,x) in enumerate(w)]
            for gi,g in enumerate(gs):
                if len(g)>1:
                    o=rnd.random()
                    a+=[((i+o)/len(g),gi,x) for i,x in enumerate(g)]
            a.sort(key=lambda t:t[0]); r=[(g,x) for _,g,x in a]
            for i in range(1,len(r)-1):
                if r[i][0]==r[i-1][0]:
                    for j in range(i+1,len(r)):
                        if r[j][0]!=r[i-1][0]: r.insert(i,r.pop(j)); break
            rows+=[x for _,x in r]
        stat.append((f,T,uni,sum(1 for x in rows if x[3]==T)))
    o=[r for l in LV.values() for r in rows if r[0]==l]
    k=next(i for i,r in enumerate(o) if r[1]=='Chào anh!'); o[0],o[k]=o[k],o[0]  # 첫 문장은 인사로
    return o,stat
if __name__=='__main__':
    o,stat=build()
    for s in stat: print(*s)
    print('합계',len(o),collections.Counter(r[0] for r in o))
    if len(sys.argv)>1: open(sys.argv[1],'w').writelines('\t'.join([f'{i:05d}',r[0],r[1],r[2],r[3]])+'\n' for i,r in enumerate(o,1))
