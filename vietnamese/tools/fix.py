import json
s=json.load(open('sel.json')); by={int(o['id']):o for o in s}; ch={'vi':[],'ko':[]}
for l in open('fixes.txt'):
    f=l.rstrip('\n').split('|'); o=by[int(f[0])]
    for k,t in(('vi',f[1]),('ko',f[2])):
        if t and o[k]!=t: o[k]=t; ch[k].append(o)
    if len(f)>3: o['src'],o['sid'],o['en']='자체 작성','',''
    else: o['edited']=True
import re
CAP=[('google','Google'),('yahoo','Yahoo'),('iphone','iPhone'),('ok Google','OK Google'),('nhật bản','Nhật Bản'),('hàn quốc','Hàn Quốc'),('việt nam','Việt Nam'),('đô la mỹ','đô la Mỹ'),('canada','Canada'),('koruna séc','koruna Séc'),('bảng anh','bảng Anh'),('giáng sinh','Giáng sinh'),('sài gòn','Sài Gòn'),('hà nội','Hà Nội'),('nữ thần tự do','Nữ thần Tự do'),('sô cô la đức','sô cô la Đức'),('mì ý','mì Ý'),('youtube','YouTube'),('facebook','Facebook'),('twitter','Twitter'),('vnexpress','VnExpress')]
for o in s:
    if o['src']=='MASSIVE':
        for a,b in CAP: o['vi']=re.sub(r'\b'+a+r'\b',b,o['vi'])  # 대소문자만 바뀌므로 음성은 그대로
        k=o['ko'].replace('삽십','삼십'); k=re.sub(r'(?<=[가-힣]) (?=(에는|에도|으로|로의|이니|까지|까지는) ?)','',k); k=re.sub(r'(?<=[가-힣]) 와 (?=[가-힣])','와 ',k)
        if k!=o['ko']:
            o['ko']=k; o['edited']=True
            if o not in ch['ko']: ch['ko'].append(o)
for k in ch: open(f'fix_{k}.tsv','w').writelines(f"{o['id']}\t{o[k]}\n" for o in ch[k]); print(k,len(ch[k]))
json.dump(s,open('final.json','w'),ensure_ascii=False)
