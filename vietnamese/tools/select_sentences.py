from wordfreq import zipf_frequency
import json,re,random,sys,collections
A=json.load(open(sys.argv[1])); OUT=sys.argv[2]; TARGET=10500
random.seed(7)
BAD_V=re.compile(r'\b(đụ|địt|cặc|lồn|đĩ|hiếp|tình dục|thủ dâm|khiêu dâm|dương vật|âm đạo|cưỡng hiếp|tự tử|tự sát|giết|chó đẻ|chết tiệt|đéo|mẹ kiếp|mày|tao|ma tuý|ma túy|phá thai|quan hệ tình dục)\b',re.I)
BAD_K=re.compile(r'씨발|시발|좆|강간|성폭|성관계|자살|섹스|포르노|개새끼|성행위|매춘|살해|죽이')
WH=re.compile(r'\b(gì|mấy|khi nào|bao giờ|ở đâu|bao nhiêu|bao lâu|thế nào|tại sao|vì sao|ai|nào|không)\b',re.I)
drop=collections.Counter(); keep=[]
for o in A:
    v,k,s=o['vi'],o['ko'],o['src']
    k=re.sub(r'^"(.*)"$',lambda m:m[1] if '""' in m[1] or m[1].count('"')%2 else m[0],k).replace('""','"')
    k=re.sub(r'(?<=[가-힣]) ?\([A-Za-zÀ-ỹ .,\'’&-]+\)','',k)
    k=re.sub(r'\s+',' ',k).strip(); v=v.strip()
    v=re.sub(r' {2,}',' ',v); k=re.sub(r'^[.,;:·\s]+','',k); v=re.sub(r'^[.,;:·\s]+','',v)
    if s!='TALPCo' and re.search(r'[”"][.,]?라고',k) and not re.search(r'[“"].*[”"]',k): drop['broken-quote']+=1; continue
    if re.search(r'\.라고',k) and '"' not in k and '“' not in k: drop['broken-quote']+=1; continue
    if v[:1].islower(): v=v[0].upper()+v[1:]
    if BAD_V.search(v) or BAD_K.search(k): drop['unsuitable']+=1; continue
    if v.count('"')%2 or k.count('"')%2:
        v2,k2=v,k
        v=v.replace('"','') if v.count('"')%2 else v; k=k.replace('"','') if k.count('"')%2 else k
    if s!='TALPCo' and s!='Tatoeba' and (v.endswith('?')!=k.endswith('?')): drop['question-mismatch']+=1; continue
    if v[-1] not in '.?!"”…)': v+='.'
    if s in('FLORES-101','NTREX-128') and (o['n']>27 or len(k)>95 or not re.search(r'[.?!”"]$',k)): drop['news-long']+=1; continue
    if s=='MASSIVE':
        qe=bool(re.match(r'(what|when|where|who|why|how|is|are|do|does|did|will|have|has|which)\b',o['en']))
        if qe!=v.endswith('?') or re.search(r'(줘|봐|라|자|해|지워|꺼|켜)\?$',k) or re.search(r'\b(alexa|olly|siri|gmail|p\. ?m|a\. ?m)\b',o['en']+v): drop['command-unclear']+=1; continue
    if re.search(r'[=*#~^\\]',v+k): drop['symbol']+=1; continue
    if s in('XNLI','NTREX-128','FLORES-101'):
        # Latin words in Korean should also be in Vietnamese
        lv=set(re.findall('[a-z]{3,}',v.lower())); lk=set(re.findall('[a-z]{3,}',k.lower()))
        if lk-lv: drop['latin-mismatch']+=1; continue
        if re.search(r'\d ?(k|tỷ|triệu|nghìn|ngàn|%)|\d[만억천조]',v+k,re.I) and s=='XNLI': drop['scaled-number']+=1; continue
    if s in('XNLI','Tatoeba'):
        w=[x for x in re.findall(r'[^\W\d_]+',v) if len(x)>1]
        if any(zipf_frequency(x.lower(),'vi')<(2.05 if s=='XNLI' else 1.2) for x in w): drop['rare-or-typo']+=1; continue
    keep.append({**o,'vi':v,'ko':k})
B=collections.defaultdict(list)
for o in keep: B[o['src']].append(o)
sel=B['TALPCo']+B['Tatoeba']+B['FLORES-101']+B['NTREX-128']+random.sample(B['MASSIVE'],max(900,TARGET-sum(len(B[z]) for z in B if z!='MASSIVE')))
x=[o for o in B['XNLI'] if o['n']>=4]; need=TARGET-len(sel); print('need XNLI',need,'have',len(x))
sel+=random.sample(x,need)
sel.sort(key=lambda o:(o['score'],o['vi']))
L=['초급','중급','고급']
for n,o in enumerate(sel,1): o['id']=f'{n:05d}'; o['level']=L[(n-1)*3//len(sel)]
json.dump(sel,open(OUT,'w'),ensure_ascii=False,indent=0)
print(dict(drop),len(sel),{s:len(B[s]) for s in B})
for l in L:
    q=[o for o in sel if o['level']==l]; print('##',l,len(q),collections.Counter(o['src'] for o in q),'avg words',sum(o['n'] for o in q)/len(q))
    for o in random.sample(q,45): print(o['id'],o['src'][:4],o['vi'],'|',o['ko'])
open('vi.tsv','w').writelines(f"{o['id']}\t{o['vi']}\n" for o in sel); open('ko.tsv','w').writelines(f"{o['id']}\t{o['ko']}\n" for o in sel)
