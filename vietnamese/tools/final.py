import json,numpy as np,collections,random
z=np.load('laser/score.npz'); sc={int(i):(float(c),float(m)) for i,c,m in zip(z['id'],z['cos'],z['margin'])}
s=json.load(open('final.json')); keep=[];bad=[]
for o in s:
    c,m=sc[int(o['id'])]; g=o['src']
    lim=0 if g in('TALPCo','Tatoeba','자체 작성') or o.get('edited') else 1
    b=lim and (c<.71 if g=='MASSIVE' else (c<.69 or m<1.0))
    if b: bad.append((min(c/.68,m if g!='MASSIVE' else 9),o))
bad.sort(key=lambda x:x[0]); print('suspect',len(bad),collections.Counter(o['src'] for _,o in bad))
cut={o['id'] for _,o in bad[:480]}
keep=[o for o in s if o['id'] not in cut]; L=['초급','중급','고급']
for n,o in enumerate(keep,1): o['old']=o['id']; o['id']=f'{n:05d}'; o['level']=L[(n-1)*3//len(keep)]
json.dump(keep,open('pub.json','w'),ensure_ascii=False); print(len(keep),collections.Counter(o['src'] for o in keep),collections.Counter(o['level'] for o in keep))
