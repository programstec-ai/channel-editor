import io,json,re,os,sys,time,urllib.parse,urllib.request
UA="ChannelEditorDict/1.0 (offline channel dictionary)"
HERE=os.path.dirname(os.path.abspath(__file__))
NAMES=os.path.join(HERE,"names2.txt")
OUT=os.path.join(HERE,"wiki.json")
def api(params):
    params=dict(params); params["format"]="json"
    url="https://en.wikipedia.org/w/api.php?"+urllib.parse.urlencode(params)
    for a in range(3):
        try:
            req=urllib.request.Request(url, headers={"User-Agent":UA})
            with urllib.request.urlopen(req, timeout=20) as r: return json.load(r)
        except Exception:
            time.sleep(3)
    return {}
def norm(s):
    s=s.lower()
    s=re.sub(r'\b(hd|sd|fhd|uhd|4k|8k)\b','',s)
    return re.sub(r'[^a-z0-9\u0600-\u06FF]','',s)
rows=[l.rstrip('\n').split('\t') for l in io.open(NAMES,encoding='utf-8') if l.strip()]
names=sorted(set(r[0] for r in rows if len(r)>2 and r[2].startswith('RULES')))
done=json.load(open(OUT)) if os.path.exists(OUT) else {}
deadline=time.time()+float(sys.argv[1] if len(sys.argv)>1 else 100)
n=0
for name in names:
    if name in done: continue
    if time.time()>deadline: break
    j=api({"action":"query","generator":"search","gsrsearch":name,"gsrlimit":"1",
           "prop":"langlinks","lllang":"ar","redirects":"1"})
    got=""
    for pid,p in j.get("query",{}).get("pages",{}).items():
        ll=p.get("langlinks")
        if ll and norm(p.get("title",""))==norm(name): got=ll[0].get("*","")
    done[name]=got
    n+=1
    time.sleep(0.3)
json.dump(done, open(OUT,"w"), ensure_ascii=False)
hits=sum(1 for v in done.values() if v)
print("done %d of %d, hits %d, this run %d" % (len(done), len(names), hits, n), flush=True)
