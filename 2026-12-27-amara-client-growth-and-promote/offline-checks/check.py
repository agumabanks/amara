"""Run from the audited repository root. Read only sources and simulate using in-memory tables."""
import hashlib
from pathlib import Path
import re
import sqlite3
import subprocess
from collections import Counter

def git(*args):
    return subprocess.check_output(['git', *args])
print('Revision', git('rev-parse','HEAD').decode().strip())
tracked=git('ls-files','-z').decode().rstrip('\0').split('\0')
groups=Counter()
prod=[]
fingerprints=hashlib.sha256()
for path in tracked:
    content=Path(path).read_bytes()
    fingerprints.update(path.encode()+b'\0'+hashlib.sha256(content).digest())
    name=next((x for x in ('app/src/main','app/src/test','flutter_ui/lib','flutter_ui/test','backend','services','scripts','amara-intel-staging','mission/','missions/','Amara-360-completion-mission','docs/','archive/') if path.startswith(x)),'other')
    groups[name]+=1
    if name=='app/src/main' and path.endswith('.kt'):
        prod.append(content.decode())
print('Files',len(tracked),'combined path and content digest',fingerprints.hexdigest())
print('Groups',dict(sorted(groups.items())))
print('Production Kotlin files',len(prod))
for token in ('observeSokoOrderOrBooking','recordCampaignTouch','recordDeliveryObservation','recordActualCost','observePartialRefund','observePaymentRecord','observePosReceipt','observeCancellationOrRefund','observeInboundCustomerMessage','snapshot.campaignAnalytics','snapshot.orders','snapshot.salesSignals'):
    print(token,'occurrences including declarations',sum(len(re.findall(r'\b'+re.escape(token)+r'\b',s)) for s in prod))
print('Local Laravel comparison')
for f in sorted(Path('backend').glob('*/app/**/*.php')):
    other=Path('..').joinpath(*f.parts[2:])
    print(f,'missing at same path' if not other.is_file() else 'same' if f.read_bytes()==other.read_bytes() else 'different')
root=Path('app/src/main/kotlin/co/sanaa/agent/core')
conn=sqlite3.connect(':memory:')
src=(root/'growth/GrowthStore.kt').read_text()
for statement in re.findall(r'db.execSQL\("(CREATE TABLE [^"]+)"',src):
    conn.execute(statement)
for i,latency in enumerate((1000,90000),1):
    conn.execute("INSERT INTO promotions VALUES (?,?,?,?,?,?)",(str(i),f'wa-group:7:{i}:test','1','PRODUCT',100,'VERIFIED'))
    conn.execute("INSERT INTO reply_results VALUES (?,?,?,?)",(str(i),latency,'DONE',100))
for query in re.findall(r'rawQuery\("(SELECT [^"]+)"',src.split('fun dashboard()')[1].split('val saved')[0]):
    print('Two synthetic shops, one promotion and reply each.',query,conn.execute(query,(0,)).fetchall())
ddl=next(s for s in (root/'AmaraMemory.kt').read_text().split('"""') if s.startswith('CREATE TABLE IF NOT EXISTS revenue_sales ('))
update=next(s for s in (root/'commerce/RevenueModel.kt').read_text().split('"""') if s.startswith('UPDATE revenue_sales\n') and 'amount_ugx - ?' in s)
conn.execute(ddl)
conn.execute("INSERT INTO revenue_sales VALUES('key','OWNER_CONFIRMED','ref','buyer','item',10000,'ACTIVE','',1000,1000)")
for i in [1,2]:
    conn.execute(update,(2000,'refund-1','key',2000))
    print('Same UGX 2,000 refund applied',i,'time(s). Remaining UGX',conn.execute("SELECT amount_ugx FROM revenue_sales").fetchone()[0])
