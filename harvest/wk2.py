import io,json,re,os,sys,time,threading,urllib.parse,urllib.request
from concurrent.futures import ThreadPoolExecutor
UA="ChannelEditorDict/1.0 (offline channel dictionary)"
HERE=os.path.dirname(os.path.abspath(__file__))
NAMES=os.path.join(HERE,"names2.txt"); OUT=os.path.join(HERE,"wiki.json")
lock=threading.Lock()
def api(params):
    params=dict(params); params["format"]="json"
    url="https://en.wikipedia.org/w/api.php?"+urllib.parse.urlencode(params)
    for a in range(4):
        try:
            req=urllib.request.Request(url, headers={"User-Agent":UA})
            with urllib.request.urlopen(req, timeout=20) as r: return json.load(r)
        except Exception as e:
            time.sleep(5 if getattr(e,"code",None)==429 else 2)
    return {}
def norm(s):
    s=s.lower(); s=re.sub(r'\b(hd|sd|fhd|uhd|4k|8k)\b','',s)
    return re.sub(r'[^a-z0-9\u0600-\u06FF]','',s)
def work(name):
    j=api({"action":"query","generator":"search","gsrsearch":name,"gsrlimit":"1",
           "prop":"langlinks","lllang":"ar","redirects":"1"})
    got=""
    for pid,p in j.get("query",{}).get("pages",{}).items():
        ll=p.get("langlinks"); t=p.get("title","")
        if ll and norm(t)==norm(name) and 'توضيح' not in ll[0].get("*",""): got=ll[0].get("*","")
    return name, got
rows=[l.rstrip('\n').split('\t') for l in io.open(NAMES,encoding='utf-8') if l.strip()]
names=sorted(set(r[0] for r in rows if len(r)>2 and r[2].startswith('RULES')))
done=json.load(open(OUT)) if os.path.exists(OUT) else {}
todo=[n for n in names if n not in done]
deadline=time.time()+float(sys.argv[1] if len(sys.argv)>1 else 100)
n=0
with ThreadPoolExecutor(max_workers=4) as ex:
    futs={}
    it=iter(todo)
    for _ in range(8):
        try: x=next(it)
        except StopIteration: break
        futs[ex.submit(work,x)]=x
    while futs and time.time()<deadline:
        for f in list(futs):
            if f.done():
                name,got=f.result(); done[name]=got; del futs[f]; n+=1
                try: x=next(it); futs[ex.submit(work,x)]=x
                except StopIteration: pass
        time.sleep(0.05)
json.dump(done, open(OUT,"w"), ensure_ascii=False)
hits=sum(1 for v in done.values() if v)
print("done %d of %d, hits %d, this run %d" % (len(done), len(names), hits, n), flush=True)
