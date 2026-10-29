import concurrent.futures,datetime,hashlib,json,pathlib,ssl,urllib.request,urllib.error
out=pathlib.Path(__file__).resolve().parent
receipt=json.loads((out/'deployment-receipt.json').read_text());base=receipt['url'];checks=[]
def check(name,passed,**detail):checks.append({'name':name,'pass':bool(passed),**detail})
def fetch(path):
    request=urllib.request.Request(base+path,headers={'Cache-Control':'no-cache','User-Agent':'LearningReleaseCheck/1'})
    try:
        with urllib.request.urlopen(request,timeout=40) as response:return response.status,response.read(),response.headers
    except urllib.error.HTTPError as error:return error.code,error.read(),error.headers
for path in ['/','/login','/import/upload','/subjects/1/questions','/practice']:
    status,data,_=fetch(path);check('page '+path,status==200 and b'<div id="app">' in data,status=status)
status,data,_=fetch('/healthz');check('frontend health',status==200 and data.strip()==b'ok',status=status)
for path in ['/api/users/me','/api/import-uploads','/api/import-uploads/1']:
    status,_,_=fetch(path);check('anonymous denied '+path,status==401,status=status)
status,data,_=fetch('/api/subjects')
subjects=json.loads(data)['data'] if status==200 else []
check('subject counts match published sets',status==200 and {s['id']:s['questionCount'] for s in subjects}=={s['id']:s['questionCount'] for s in receipt['subjectsAfter']},status=status)
check('published question-bank subject filter is nonzero',sum(s['questionCount']>0 for s in subjects)==sum(s['questionCount']>0 for s in receipt['subjectsAfter']) and any(s['questionCount']>0 for s in subjects),subjectsWithQuestions=sum(s['questionCount']>0 for s in subjects))
check('set counts match nonempty published sets', {s['id']:s.get('questionSetCount') for s in subjects}=={s['id']:s['questionSetCount'] for s in receipt['subjectsAfter']} and all(isinstance(s.get('questionSetCount'),int) for s in subjects))
class RedirectsOff(urllib.request.HTTPRedirectHandler):
    def redirect_request(self,*args,**kwargs):return None
opener=urllib.request.build_opener(RedirectsOff())
try:response=opener.open('http://150.158.179.219/import/upload',timeout=30)
except urllib.error.HTTPError as error:response=error
check('HTTP redirects to HTTPS',response.code in [301,302,307,308] and response.headers.get('Location')==base+'/import/upload',status=response.code)
def asset_check(asset):
    status,data,_=fetch(asset['path']);return {'name':'asset '+asset['path'],'pass':status==200 and hashlib.sha256(data).hexdigest()==asset['sha256'],'status':status,'sha256':hashlib.sha256(data).hexdigest()}
with concurrent.futures.ThreadPoolExecutor(max_workers=5) as pool:
    checks.extend(pool.map(asset_check,receipt['assets']))
report={'commit':receipt['commit'],'checkedAt':datetime.datetime.now(datetime.timezone.utc).isoformat(),'passed':sum(c['pass'] for c in checks),'total':len(checks),'checks':checks}
(out/'public-checks.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
print(json.dumps({k:v for k,v in report.items() if k!='checks'}));print(json.dumps([c for c in checks if not c['pass']]))
assert report['passed']==report['total']
