import json, time, urllib.parse, urllib.request, os
UA="ChannelEditorDict/1.0 (offline channel dictionary)"
H="/tmp/harvest"; PAUSE=0.9
def get(params):
    params=dict(params); params["format"]="json"
    url="https://en.wikipedia.org/w/api.php?"+urllib.parse.urlencode(params)
    for a in range(5):
        try:
            req=urllib.request.Request(url, headers={"User-Agent":UA})
            with urllib.request.urlopen(req, timeout=25) as r:
                return json.load(r)
        except Exception as e:
            time.sleep(15 if getattr(e,"code",None)==429 else 3)
    return {}
def log(m): print(m, flush=True)

cats_p=H+"/cats5.json"
if os.path.exists(cats_p):
    cats=json.load(open(cats_p))
else:
    roots=["Category:Television stations by country","Category:Radio stations by country",
           "Category:Television networks","Category:Arabic-language television stations",
           "Category:Television stations"]
    seen=set(); queue=[(c,0) for c in roots]; cats=[]
    while queue:
        c,d=queue.pop(0)
        if c in seen: continue
        seen.add(c); cats.append(c)
        if d>=1: continue
        cont={}
        while True:
            p={"action":"query","list":"categorymembers","cmtitle":c,"cmtype":"subcat","cmlimit":"500"}
            p.update(cont); j=get(p); time.sleep(PAUSE)
            for m in j.get("query",{}).get("categorymembers",[]):
                if m["title"] not in seen: queue.append((m["title"],d+1))
            if "continue" in j: cont=j["continue"]
            else: break
        if len(seen)>700: break
    json.dump(cats, open(cats_p,"w"))
log("categories %d"%len(cats))

done_p=H+"/done5.txt"
done=set(open(done_p).read().split("\n")) if os.path.exists(done_p) else set()
out=open(H+"/pairs5.tsv","a",encoding="utf-8"); dl=open(done_p,"a",encoding="utf-8")
t0=time.time(); pages=0
for c in cats:
    if c in done: continue
    if time.time()-t0>80: break
    cont={}
    while True:
        p={"action":"query","generator":"categorymembers","gcmtitle":c,"gcmtype":"page",
           "gcmlimit":"500","prop":"langlinks","lllang":"ar"}
        p.update(cont); j=get(p); time.sleep(PAUSE)
        for pid,page in j.get("query",{}).get("pages",{}).items():
            pages+=1
            for ll in page.get("langlinks",[]) or []:
                if ll.get("lang")=="ar":
                    out.write("%s\t%s\n"%(page.get("title",""), ll.get("*","")))
        if "continue" in j: cont=j["continue"]
        else: break
    dl.write(c+"\n"); dl.flush(); out.flush()
out.close(); dl.close()
print("pages %d, categories done %d of %d"%(pages, len(done), len(cats)), flush=True)
