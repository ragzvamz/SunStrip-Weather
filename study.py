# One-off study: which free signals warn of rain at Indian airports? June to December 2026.
import requests, json, gzip, time, os, datetime as dt, numpy as np, eccodes as ec
from concurrent.futures import ThreadPoolExecutor
S={"VOBL":(13.20,77.71),"VABB":(19.09,72.87),"VIDP":(28.57,77.12),"VOMM":(12.99,80.18),"VECC":(22.65,88.45),"VOHS":(17.23,78.43),"VAAH":(23.07,72.63),"VEGT":(26.11,91.59),"VOCI":(10.15,76.40),"VILK":(26.76,80.89)}
os.makedirs("data",exist_ok=True); H={"User-Agent":"SunStrip rain study"}
A,B=dt.date(2026,6,1),dt.date(2026,12,30)
def get(u,**k):
    for i in range(6):
        try:
            r=requests.get(u,headers={**H,**k.pop("h",{})},timeout=(10,120 if 'mesonet' in u else 20),**k)
            if r.status_code in(200,206): return r
            if r.status_code==404: return None
            err=r.status_code
        except Exception as e: err=type(e).__name__
        time.sleep(5*(i+1))
    print("failed",u[:90],err,flush=True)
import sys; PART=sys.argv[1]
def air():
    out=gzip.open("data/metar.gz","wt")
    for s in S:
        r=get("https://mesonet.agron.iastate.edu/cgi-bin/request/asos.py",params=dict(station=s,data="metar",year1=A.year,month1=A.month,day1=A.day,year2=B.year,month2=B.month,day2=B.day+1,tz="Etc/UTC",format="onlycomma",latlon="no",missing="empty",trace="empty"))
        t=r.text if r else ""; print(s,"metar lines",t.count("\n"),flush=True); out.write(t); time.sleep(5)
    out.close()
    out=gzip.open("data/taf.gz","wt")
    for s in S:
        r=get("https://mesonet.agron.iastate.edu/cgi-bin/request/taf.py",params=dict(station=s,sts=f"{A}T00:00Z",ets=f"{B}T23:59Z",fmt="csv",tz="UTC"))
        t=r.text if r else ""; print(s,"taf lines",t.count("\n"),t[:300].replace("\n","|"),flush=True); out.write(t); time.sleep(5)
    out.close()
if PART=='air': air(); sys.exit()
T0=time.time()
def one(a):
    day,run,step=a; st="oper" if run in(0,12) else "scda"
    base=f"https://ecmwf-forecasts.s3.eu-central-1.amazonaws.com/{day:%Y%m%d}/{run:02d}z/ifs/0p25/{st}/{day:%Y%m%d}{run:02d}0000-{step}h-{st}-fc"
    r=get(base+".index")
    if not r: return None
    m=[j for j in map(json.loads,r.text.splitlines()) if j["param"]=="tp"]
    if not m: return None
    o,l=m[0]["_offset"],m[0]["_length"]; g=get(base+".grib2",h={"Range":f"bytes={o}-{o+l-1}"})
    if not g: return None
    h=ec.codes_new_from_message(g.content); v=ec.codes_get_values(h); ni,nj=ec.codes_get(h,"Ni"),ec.codes_get(h,"Nj")
    la,lo=ec.codes_get(h,"latitudeOfFirstGridPointInDegrees"),ec.codes_get(h,"longitudeOfFirstGridPointInDegrees"); u=ec.codes_get(h,"units"); ec.codes_release(h)
    v=v.reshape(nj,ni); k=1000 if u=="m" else 1; row=[]
    for y,x in S.values():
        i,j=round((la-y)/.25),round(((x-lo)%360)/.25); row+=[round(float(v[i,j])*k,2),round(float(v[i-1:i+2,j-1:j+2].max())*k,2)]
    return [f"{day:%Y%m%d}{run:02d}",step,*row]
days=[A+dt.timedelta(d) for d in range((B-A).days+1)]; days=[d for d in days if d.month==int(PART)]
jobs=[(d,r,s) for d in days for r in(0,6,12,18) for s in range(3,28,3)]
print("first",one(jobs[0]),round(time.time()-T0,1),flush=True); res=[]
def flush():
    good=[r for r in res if r]
    with gzip.open(f"data/ec{PART}.gz","wt") as f: f.write("run,step,"+",".join(f"{s},{s}_near" for s in S)+"\n"+"\n".join(",".join(map(str,r)) for r in good))
    print("ecmwf fields",len(good),"of",len(jobs),round(time.time()-T0),"s",flush=True)
with ThreadPoolExecutor(6) as p:
    for n,r in enumerate(p.map(one,jobs)):
        res.append(r)
        if n%100==99: flush()
flush()
