import json, time, urllib.parse, urllib.request, os

UA = "ChannelEditorDict/1.0 (offline channel dictionary)"
API = "https://en.wikipedia.org/w/api.php"
H = "/tmp/harvest"
PAUSE = 1.0

countries = """Algeria|Egypt|Morocco|Tunisia|Libya|Saudi Arabia|United Arab Emirates|Qatar|Kuwait|Bahrain|Oman|Yemen|Jordan|Lebanon|Syria|Iraq|Palestine|Sudan|Mauritania|Somalia|Djibouti|Comoros|Turkey|Iran|Israel|Pakistan|India|Bangladesh|Sri Lanka|Nepal|Afghanistan|Indonesia|Malaysia|Singapore|Thailand|Vietnam|Philippines|China|Japan|South Korea|North Korea|Taiwan|Hong Kong|Australia|New Zealand|United States|Canada|Mexico|Brazil|Argentina|Chile|Colombia|Peru|Venezuela|Ecuador|Bolivia|Paraguay|Uruguay|Cuba|Dominican Republic|Guatemala|Honduras|El Salvador|Nicaragua|Costa Rica|Panama|United Kingdom|Ireland|France|Germany|Italy|Spain|Portugal|Netherlands|Belgium|Luxembourg|Switzerland|Austria|Denmark|Sweden|Norway|Finland|Iceland|Poland|Czech Republic|Slovakia|Hungary|Romania|Bulgaria|Greece|Cyprus|Malta|Croatia|Serbia|Slovenia|Bosnia and Herzegovina|Montenegro|North Macedonia|Albania|Kosovo|Estonia|Latvia|Lithuania|Belarus|Ukraine|Moldova|Russia|Georgia (country)|Armenia|Azerbaijan|Kazakhstan|Uzbekistan|Turkmenistan|Kyrgyzstan|Tajikistan|Mongolia|Nigeria|Ghana|Kenya|Ethiopia|South Africa|Senegal|Ivory Coast|Cameroon|Uganda|Tanzania|Zimbabwe|Zambia|Angola|Mozambique|Namibia|Botswana|Rwanda|Burkina Faso|Mali|Niger|Chad|Guinea|Benin|Togo|Gabon|Congo|Democratic Republic of the Congo|Madagascar|Mauritius|Malawi|Sierra Leone|Liberia|Gambia|Cape Verde|Malta""".split("|")

cats = ["Category:Television channels", "Category:Arabic-language television stations",
        "Category:Satellite television channels", "Category:News television channels",
        "Category:Sports television channels", "Category:Children's television channels",
        "Category:Music television channels", "Category:Film television channels",
        "Category:Religious television channels", "Category:Television networks",
        "Category:International broadcasters", "Category:Radio stations"]
for c in countries:
    cats.append("Category:Television channels in %s" % c)
    cats.append("Category:Radio stations in %s" % c)
    cats.append("Category:Television stations in %s" % c)

def get(params):
    params = dict(params); params["format"] = "json"
    url = API + "?" + urllib.parse.urlencode(params)
    for attempt in range(5):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": UA})
            with urllib.request.urlopen(req, timeout=25) as r:
                return json.load(r)
        except Exception as e:
            time.sleep(12 if getattr(e, "code", None) == 429 else 3)
    return {}

done_p = H + "/done4.txt"
done = set(open(done_p).read().split("\n")) if os.path.exists(done_p) else set()
out = open(H + "/pairs4.tsv", "a", encoding="utf-8")
dl = open(done_p, "a", encoding="utf-8")
t0 = time.time(); pages = 0
for c in cats:
    if c in done: continue
    if time.time() - t0 > 85: break
    cont = {}
    while True:
        p = {"action": "query", "generator": "categorymembers", "gcmtitle": c, "gcmtype": "page",
             "gcmlimit": "500", "prop": "langlinks", "lllang": "ar"}
        p.update(cont); j = get(p); time.sleep(PAUSE)
        for pid, page in j.get("query", {}).get("pages", {}).items():
            pages += 1
            for ll in page.get("langlinks", []) or []:
                if ll.get("lang") == "ar":
                    out.write("%s\t%s\n" % (page.get("title", ""), ll.get("*", "")))
        if "continue" in j: cont = j["continue"]
        else: break
    dl.write(c + "\n"); dl.flush(); out.flush()
out.close(); dl.close()
print("pages", pages, "cats done", len(done), "of", len(cats), flush=True)
