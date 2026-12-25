import csv,json,re,sys,glob,collections,random,unicodedata
from wordfreq import zipf_frequency
D=sys.argv[1]; OUT=sys.argv[2]
rows=[]
lines=lambda p:open(p,encoding='utf-8').read().split('\n')
def add(src,sid,v,k,e): rows.append((src,sid,v,k,e))
# TALPCo
t=glob.glob(D+'/talpco/*')[0]
T={l:dict(x.split('\t')[:2] for x in lines(f'{t}/{l}/data_{l}.txt') if '\t' in x) for l in('vie','kor','eng')}
for i in T['vie']:
    if i in T['kor']: add('TALPCo',i,T['vie'][i],T['kor'][i],T['eng'].get(i,''))
# Tatoeba
R=lambda f:[l.split('\t') for l in lines(f'{D}/tato/{f}.tsv') if l]
S={l:{r[0]:r[2] for r in R(l)} for l in('vie','kor','eng')}
ve=collections.defaultdict(list); ek=collections.defaultdict(list); best={}
for a,b in R('kor-eng'): ek[b].append(a)
for v,e in R('vie-eng'):
    ve[v].append(e)
for v,k in R('vie-kor'):
    if v in S['vie'] and k in S['kor']: best[v]=(k,next((S['eng'][e] for e in ve[v] if e in S['eng']),''))
for v,es in ve.items():
    if v in best or v not in S['vie']: continue
    for e in es:
        c=[k for k in ek.get(e,()) if k in S['kor']]
        if c and e in S['eng']: best[v]=(c[0],S['eng'][e]); break
for v,(k,e) in best.items(): add('Tatoeba',v+'-'+k,S['vie'][v],S['kor'][k],e)
# FLORES / NTREX
for sp in('dev','devtest'):
    p=f'{D}/flores/flores101_dataset/{sp}/'
    for n,(v,k,e) in enumerate(zip(lines(p+'vie.'+sp),lines(p+'kor.'+sp),lines(p+'eng.'+sp)),1):
        if v: add('FLORES-101',f'{sp}-{n}',v,k,e)
for n,(v,k,e) in enumerate(zip(lines(D+'/ntrex/vie.txt'),lines(D+'/ntrex/kor.txt'),lines(D+'/ntrex/eng-US.txt')),1):
    if v: add('NTREX-128',str(n),v,k,e)
# XNLI hypotheses
for sp in('dev','test'):
    X=[r for r in csv.reader(open(f'{D}/xnli/XNLI-1.0/xnli.{sp}.tsv',encoding='utf-8'),delimiter='\t',quoting=csv.QUOTE_NONE)]
    vi=[r for r in X if r[0]=='vi']; en=[r for r in X if r[0]=='en']
    ko=[l.rstrip('\r').split('\t') for l in lines(f'{D}/xnli/xnli.{sp}.ko.tsv')[1:] if l]
    assert len(vi)==len(en)==len(ko) and all(a[9]==b[9] and a[1]==c[2] for a,b,c in zip(vi,en,ko)),(len(vi),len(ko))
    for a,b,c in zip(vi,en,ko): add('XNLI',f'{sp}-{a[9]}',a[7],c[1],b[7])
# MASSIVE: high human ratings, no named-entity slots
J=lambda l:{(j:=json.loads(x))['id']:j for x in open(f'{D}/massive/1.1/data/{l}.jsonl',encoding='utf-8')}
mk,mv,me=J('ko-KR'),J('vi-VN'),J('en-US')
NE=re.compile(r'\[(person|place_name|artist_name|song_name|business_name|movie_name|playlist_name|media_type|podcast_name|radio_name|audiobook_name|game_name|app_name|email_address|transport_agency|currency_name|timeofday|time_zone|device_type|date|time|general_frequency) :')
ok=lambda j:(q:=j.get('judgments') or []) and all(x['intent_score']==1 and x['slots_score']==1 and x['grammar_score']>=3 and x['spelling_score']==2 for x in q) and all(s['method']=='translation' for s in j['slot_method'])
NE=re.compile(r'\[(person|place_name|artist_name|song_name|business_name|movie_name|playlist_name|podcast_name|radio_name|audiobook_name|game_name|app_name|media_type|email_address|transport_agency) :')
for i in mv:
    if i in mk and ok(mv[i]) and ok(mk[i]) and not NE.search(mv[i]['annot_utt']+mk[i]['annot_utt']+me[i]['annot_utt']): add('MASSIVE',i,mv[i]['utt'],mk[i]['utt'],me[i]['utt'])
raw=collections.Counter(r[0] for r in rows)
VI=re.compile(r'[ăâđêôơưàáạảãằắặẳẵầấậẩẫèéẹẻẽềếệểễìíịỉĩòóọỏõồốộổỗờớợởỡùúụủũừứựửữỳýỵỷỹ]',re.I)
def cl(s):
    s=unicodedata.normalize('NFC',s).replace('\u200b','').replace('\ufeff','').replace('…','...')
    s=re.sub(r'\s+',' ',s).strip(); s=re.sub(r' +([,.?!;:])(?=\s|$)',r'\1',s); s=re.sub(r'([^.])\.\.$',r'\1.',s)
    return s
def q(s): return bool(re.search(r'\b(không|chưa|gì|nào|đâu|khi nào|bao giờ|bao nhiêu|bao lâu|mấy|ai|sao|thế nào|như thế nào|phải không|à|nhỉ)$',s)) or bool(re.match(r'(tại sao|vì sao|khi nào|bao giờ|ai |cái gì|mấy giờ|có phải)',s))
drop=collections.Counter(); seenv=set(); seenk=collections.Counter(); keyset=collections.Counter(); out=[]
for src,sid,v,k,e in rows:
    v,k,e=cl(v),cl(k),cl(e)
    if src=='MASSIVE':
        qe=bool(re.match(r"(what|when|where|who|why|how|is|are|do|does|did|will|can|could|have|has|which|whats)\b",e)) 
        k=re.sub(r'(?<=[가-힣]) (?=(은|는|이|가|을|를|에|의|도|로|에서|까지|부터|이야|야)( |$))','',k)
        end='?' if q(v) else '.'
        v=v[0].upper()+v[1:]+end
        if end=='?': k+='?'
        else: k+='.'
    n=len(v.split())
    if not v or not k: drop['empty']+=1; continue
    if not VI.search(v) : drop['no-vi-diacritics']+=1; continue
    if len(re.findall('[가-힣]',k))<max(2,.5*len(re.sub(r'[\W\d_]','',k))): drop['not-korean']+=1; continue
    if n<2 or n>32 or (src=='XNLI' and not 4<=n<=20) or (src=='MASSIVE' and not 4<=n<=14): drop['length']+=1; continue
    if re.search(r'https?:|www\.|@|[<>{}\[\]|_=]|&\w+;',v+k): drop['markup']+=1; continue
    if re.search(r'[\u4e00-\u9fff\u3040-\u30ff\u0400-\u04ff\u0e00-\u0e7f]',v+k): drop['other-script']+=1; continue
    r=len(re.sub(r'\s','',k))/len(re.sub(r'\s','',v))
    if (n>4 and not .22<=r<=1.3) or r>2.2: drop['length-ratio']+=1; continue
    if sorted(re.findall(r'\d{2,}',v))!=sorted(re.findall(r'\d{2,}',k)) and src in('XNLI','NTREX-128','FLORES-101'):
        a,b=set(re.findall(r'\d{3,}',v)),set(re.findall(r'\d{3,}',k))
        if a!=b and not re.search(r'[만억천조]',k): drop['number-mismatch']+=1; continue
    kv=re.sub(r'\W+',' ',v.lower()).strip(); kk=re.sub(r'\W+','',k)
    if kv in seenv: drop['dup-vi']+=1; continue
    if seenk[kk]>=2: drop['dup-ko']+=1; continue
    if src=='MASSIVE':
        sk=' '.join(sorted(set(kv.split())-set('tôi của hãy vui lòng làm ơn cho cái những các một hôm nay này'.split())))
        if keyset[sk]>=1: drop['near-dup']+=1; continue
        keyset[sk]+=1
    seenv.add(kv); seenk[kk]+=1
    ws=[w for w in kv.split() if not w.isdigit()]
    z=sorted(zipf_frequency(w,'vi') for w in ws); rare=sum(6-min(6,x) for x in z[:max(1,len(z)//3)])/max(1,len(z)//3)
    out.append(dict(src=src,sid=sid,vi=v,ko=k,en=e,n=n,score=round(n+2.2*rare+(3 if re.search(r'[,;:]',v) else 0),2)))
print('raw',dict(raw)); print('drop',dict(drop)); print('kept',len(out),collections.Counter(o['src'] for o in out))
json.dump(out,open(OUT,'w'),ensure_ascii=False)
random.seed(5)
for s in raw:
    print('##',s)
    for o in random.sample([o for o in out if o['src']==s],12): print(o['score'],o['vi'],'|',o['ko'],'|',o['en'][:90])
