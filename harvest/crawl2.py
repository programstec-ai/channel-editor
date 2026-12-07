import json, time, urllib.parse, urllib.request, os, sys

UA = "ChannelEditorDict/1.0 (offline dictionary build)"
API = "https://en.wikipedia.org/w/api.php"
H = "/tmp/harvest"

def get(params):
    params = dict(params); params["format"] = "json"
    url = API + "?" + urllib.parse.urlencode(params)
    for attempt in range(3):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": UA})
            with urllib.request.urlopen(req, timeout=25) as r:
                return json.load(r)
        except Exception:
            time.sleep(1.0 + attempt)
    return {}

def load_cats():
    p = H + "/cats.json"
    if os.path.exists(p):
        return json.load(open(p))
    roots = ["Category:Television channels", "Category:Radio stations", "Category:Satellite television"]
    seen, queue, cats = set(), [(c, 0) for c in roots], []
    while queue:
        c, d = queue.pop(0)
        if c in seen: continue
        seen.add(c); cats.append(c)
        if d >= 3: continue
        cont = {}
        while True:
            p2 = {"action": "query", "list": "categorymembers", "cmtitle": c, "cmtype": "subcat", "cmlimit": "500"}
            p2.update(cont)
            j = get(p2)
            for m in j.get("query", {}).get("categorymembers", []):
                if m["title"] not in seen: queue.append((m["title"], d + 1))
            if "continue" in j: cont = j["continue"]
            else: break
        if len(seen) > 3500: break
    json.dump(cats, open(p, "w"))
    return cats

cats = load_cats()
print("categories", len(cats), flush=True)
done = set()
if os.path.exists(H + "/done.txt"):
    done = set(open(H + "/done.txt").read().split("\n"))
out = open(H + "/pairs.tsv", "a", encoding="utf-8")
donelog = open(H + "/done.txt", "a", encoding="utf-8")
pages = 0
t0 = time.time()
for c in cats:
    if c in done: continue
    if time.time() - t0 > 3000 or pages > 60000: break
    cont = {}
    while True:
        p = {"action": "query", "generator": "categorymembers", "gcmtitle": c, "gcmtype": "page",
             "gcmlimit": "500", "prop": "langlinks", "lllang": "ar"}
        p.update(cont)
        j = get(p)
        for pid, page in j.get("query", {}).get("pages", {}).items():
            pages += 1
            for ll in page.get("langlinks", []) or []:
                if ll.get("lang") == "ar":
                    out.write("%s\t%s\n" % (page.get("title", ""), ll.get("*", "")))
        if "continue" in j: cont = j["continue"]
        else: break
    donelog.write(c + "\n"); donelog.flush(); out.flush()
    if pages % 5000 < 500:
        print("pages", pages, "lines", os.path.getsize(H + "/pairs.tsv"), flush=True)
out.close(); donelog.close()
print("DONE pages", pages, flush=True)
