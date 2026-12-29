"""make_talk.py 가 만든 목록과 voice/ 의 음성으로 표 파일을 만든다. 사용: python3 export.py 목록.tsv"""
import csv,os,shutil,sys
from openpyxl import Workbook
from openpyxl.styles import Font,PatternFill,Alignment
R=os.path.join(os.path.dirname(os.path.abspath(__file__)),'..'); BASE='https://geatalius.github.io/vietnamese/'
def dur(p):
    b=open(p,'rb').read(); k=b.rfind(b'OggS'); return round((int.from_bytes(b[k+6:k+14],'little')-312)/48000,2)
rows=[]; miss=[]; odd=[]
for l in open(sys.argv[1]):
    i,lv,vi,ko,t=l.rstrip('\n').split('\t'); p=[f'voice/{g}/{i[:3]}/{i}.ogg' for g in('vi','ko')]; d=[]
    for g,x,s in zip(('vi','ko'),p,(vi,ko)):
        if not os.path.exists(f'{R}/{x}'): miss.append(x); d.append(0); continue
        d.append(dur(f'{R}/{x}')); q=d[-1]/max(len(s.replace(' ','')),4)
        if not (.035<q<.25 if g=='vi' else .05<q<.4): odd.append((i,g,s,d[-1],round(q,3)))
    rows.append([i,lv,t,vi,ko,*p,*d])
print('문장',len(rows),'없는 음성',len(miss),miss[:3]); print('길이 이상',len(odd)); [print(x) for x in odd[:40]]
print('재생 시간(시간)',round(sum(r[7]+r[8]+1.35 for r in rows)/3600,1))
if miss: sys.exit(1)
os.makedirs(R+'/data',exist_ok=True); shutil.copyfile(sys.argv[1],R+'/data/sentences.tsv')
H=['번호','난이도','상황','베트남어','한국어','베트남어 음성','한국어 음성','베트남어 길이(초)','한국어 길이(초)']
with open(R+'/data/vietnamese-sentences.csv','w',encoding='utf-8-sig',newline='') as f: w=csv.writer(f); w.writerow(H); w.writerows(rows)
wb=Workbook(); wb.remove(wb.active)
for L in('초급','중급','고급'):
    ws=wb.create_sheet(L); ws.append(H); ws.freeze_panes='F2'
    for c in ws[1]: c.font=Font(bold=True,color='FFFFFF'); c.fill=PatternFill('solid',fgColor='C8201E')
    for r in rows:
        if r[1]!=L: continue
        ws.append(r); n=ws.max_row
        for c in(6,7): x=ws.cell(n,c); x.hyperlink=BASE+r[c-1]; x.value='듣기'; x.font=Font(color='1F66A6',underline='single')
        for c in(4,5): ws.cell(n,c).alignment=Alignment(wrap_text=True,vertical='top')
    for k,w in zip('ABCDEFGHI',(8,8,24,52,48,12,12,16,14)): ws.column_dimensions[k].width=w
    ws.auto_filter.ref=ws.dimensions
wb.save(R+'/data/vietnamese-sentences.xlsx')
