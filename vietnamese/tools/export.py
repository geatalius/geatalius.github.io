import json,csv,os,subprocess,shutil,sys,wave
from multiprocessing import Pool
R=sys.argv[1]; s=json.load(open('pub.json'))
def dur(p):
    b=open(p,'rb').read(); k=b.rfind(b'OggS'); return round((int.from_bytes(b[k+6:k+14],'little')-312)/48000,2)
os.makedirs(R+'/data',exist_ok=True); shutil.rmtree(R+'/audio',ignore_errors=True); miss=[]; rows=[]
for o in s:
    r=[o['id'],o['level'],o['vi'],o['ko'],o['en']]; d=[]
    for l in('vi','ko'):
        a=f"audio/{l}/{o['old'][:3]}/{o['old']}.ogg"; rel=f"audio/{l}/{o['id'][:3]}/{o['id']}.ogg"; b=R+'/'+rel
        if not os.path.exists(a): miss.append(a); r.append(''); d.append(0); continue
        os.makedirs(os.path.dirname(b),exist_ok=True); shutil.copyfile(a,b); r.append(rel); d.append(dur(b))
    rows.append(r+d+[o['src'],o['sid'],'예' if o.get('edited') else ''])
H=['번호','난이도','베트남어','한국어','영어(원자료)','베트남어 음성','한국어 음성','베트남어 길이(초)','한국어 길이(초)','출처','출처 번호','번역 수정']
print('missing',len(miss),miss[:5])
open(R+'/data/sentences.tsv','w').writelines('\t'.join(r[:4])+'\n' for r in rows)
with open(R+'/data/vietnamese-sentences.csv','w',encoding='utf-8-sig',newline='') as f: w=csv.writer(f); w.writerow(H); w.writerows(rows)
from openpyxl import Workbook
from openpyxl.styles import Font,PatternFill,Alignment
wb=Workbook(); wb.remove(wb.active); BASE='https://geatalius.github.io/vietnamese/'
for L in('초급','중급','고급'):
    ws=wb.create_sheet(L); ws.append(H); ws.freeze_panes='E2'
    for c in ws[1]: c.font=Font(bold=True,color='FFFFFF'); c.fill=PatternFill('solid',fgColor='C8201E')
    for r in rows:
        if r[1]!=L: continue
        ws.append([x if not(isinstance(x,str) and x[:1] in '=+-@') else "'"+x for x in r]); n=ws.max_row
        for c in(6,7):
            x=ws.cell(n,c); x.hyperlink=BASE+r[c-1]; x.value='듣기'; x.font=Font(color='1F66A6',underline='single')
        for c in(3,4,5): ws.cell(n,c).alignment=Alignment(wrap_text=True,vertical='top')
    for k,w in zip('ABCDEFGHIJKL',(8,8,55,50,45,12,12,14,14,13,14,10)): ws.column_dimensions[k].width=w
    ws.auto_filter.ref=ws.dimensions
wb.save(R+'/data/vietnamese-sentences.xlsx')
v=[r[7] for r in rows]; k=[r[8] for r in rows]; print('hours',sum(v)/3600,sum(k)/3600,'with gaps',(sum(v)+sum(k)+1.35*len(rows))/3600)
sus=[]
for r in rows:
    for l,t,d in(('vi',r[2],r[7]),('ko',r[3],r[8])):
        n=len(t.replace(' ','')); q=d/max(n,4)
        if d and ((l=='vi' and not .035<q<.22) or (l=='ko' and not .05<q<.38)): sus.append((r[0],l,t,d,round(q,3)))
print('duration outliers',len(sus)); [print(x) for x in sus[:25]]
json.dump(sus,open('sus.json','w'),ensure_ascii=False)
