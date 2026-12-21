"""Read real loopback, unmodified workload and virtual command logs. Standard library only."""
from pathlib import Path
import collections as co,statistics as st,csv,sys,math
root=Path(sys.argv[1])
def read(side,name):
 with (root/side/(name+'.csv')).open() as f:return list(csv.DictReader(f))
def save(name,rows):
 with (root/(name+'.csv')).open('w',newline='') as f:
  w=csv.DictWriter(f,fieldnames=rows[0]);w.writeheader();w.writerows(rows)
def group(rows,key='run'):
 out=co.defaultdict(list)
 for r in rows:out[r[key]].append(r)
 return out
def pct(l,q):return round(sorted(l)[max(0,math.ceil(len(l)*q)-1)],3) if l else ''
def gaps(r):return [(b-a)/1000 for a,b in zip(r,r[1:])]
def stats(arr):
 return dict(n=len(arr),median=round(st.median(arr),3),p95=pct(arr,.95),maximum=round(max(arr),3))
scenes='corner straight low kerbs bumps bounce zero'.split()
wire=[];timing=[];occ=[];summaries=[];detail=[];cases={};applies={};seen={};totals={};runstats={}
for side in ['ref','b1']:
 rx=read(side,'live-receive');tx=read(side,'live-send')
 assert len(rx)==len(tx)==200
 for i,(a,b) in enumerate(zip(rx,tx),1):
  assert int(a['seq'])==int(b['seq'])==i and a['strength']==b['strength'] and a['source']=='1'
 seen[side]=[(r['seq'],r['strength']) for r in rx]
 for rs,k,field in [(tx,'send_gap_ms','send_ns'),(rx,'read_gap_ms','rx_ns'),(rx,'state_gap_ms','publish_ns'),(rx,'read_to_state_us','processing_ns')]:
  arr=[int(r[field])/1000 for r in rs]
  wire.append(dict(build=side,metric=k,**stats(arr if field=='processing_ns' else gaps(arr))))
 for k,rows in group(read(side,'workload'),'kind').items():
  item=dict(build=side,callback=k,**stats([int(r['ns'])/1000 for r in rows]))
  item['median_gross_bytes']=st.median(int(r['bytes']) for r in rows);timing.append(item)
 packets=group(read(side,'packets'),'profile')
 frames=group(read(side,'frames'));api=group(read(side,'api'))
 runstats[side]={r['run']:r for r in read(side,'trials')}
 assert len(frames)==42
 cases[side]={};applies[side]={}
 for run,f in frames.items():
  mode,hz,phase,motor=run.split('_')
  pack=packets['network' if mode=='network' else 'regular']
  pk={r['seq']:r for r in pack if r['accepted']=='true'}
  log=[r for r in api[run] if r['stage']!='end' and r['event'] in ('emit','cancel')]
  cases[side][run]=log
  applies[side][run]=[(x['t_us'],x['apply'],x['scaled'],x['result']) for x in f]
  pnl=runstats[side][run]
  assert len(log)==int(pnl['emits'])+int(pnl['cancels'])
  if mode not in ('startup','focus','motionGap','stall','blind'):
   assert pnl['gate_zero']=='0' and pnl['inhibits']=='0'
   assert all(x['eligible']=='true' for x in f)
  # Ideal replacement model only. An explicit stop truncates a pulse only when it calls cancel().
  segments=[]
  for i,r in enumerate(log):
   if r['event']!='emit':continue
   t=int(r['t_us']);end=min(t+int(r['duration_ms'])*1000,int(log[i+1]['t_us']) if i+1<len(log) else 7000000,7000000)
   segments.append((t,end,int(r['value'])))
  seen_frames=group(f,'seq')
  accepted=set(pk)
  for seq,x in pk.items():
   if int(x['strength'])<160:continue
   views=seen_frames[seq]
   hits=[q for q in views if q['result']=='emit']
   first=int(x['state_at_us'])
   occ.append(dict(build=side,run=run,scene=x['scene'],seq=seq,level=x['strength'],frame_delay_us=int(views[0]['t_us'])-first if views else '',emit_delay_us=int(hits[0]['t_us'])-first if hits else '',outcome='emitted' if hits else '+'.join(q['result'] for q in views) if views else 'no_frame'))
  for j,scene in enumerate(scenes+['whole']):
   l,h=(j*1000000,(j+1)*1000000) if j<7 else (0,7000000)
   sub=[q for q in f if l<=int(q['t_us'])<h]
   em=[q for q in sub if q['result']=='emit']
   t=[int(q['t_us']) for q in em]
   incoming=[x for x in pk.values() if l<=int(x['state_at_us'])<h]
   peaks=[x['seq'] for x in incoming if int(x['strength'])>=160]
   req=co.Counter(q['result'] for q in sub)
   high=sum(any(q['result']=='emit' for q in seen_frames[n]) for n in peaks)
   widths=[(max(0,min(end,h)-max(start,l)),amp) for start,end,amp in segments]
   duty=sum(w for w,a in widths)/(h-l)
   mag=sum(w*a for w,a in widths)/(h-l)
   delays=[(int(q['t_us'])-int(q['packet_us']))/1000 for q in em]
   row=dict(build=side,run=run,scene=scene,packets=len(incoming),frames=len(sub),applies=len(sub)-req['skipped'],emits=len(em),cancels=sum(q['event']=='cancel' and l<=int(q['t_us'])<h for q in log),spacing=req['spacing'],similar=req['similar'],below_no_cancel=req['below'],duty_pct=round(duty*100,3),mean_requested_amp=round(mag,3) if motor=='amplitude' else '',median_emit_gap_ms=pct(gaps(t),.5),max_emit_gap_ms=pct(gaps(t),1),p95_packet_age_at_emit_ms=pct(delays,.95),peaks=len(peaks),peaks_passed=high,no_frame_peaks=sum(not seen_frames[n] for n in peaks),unseen_packets=sum(not seen_frames[n['seq']] for n in incoming))
   (summaries if j==7 else detail).append(row)
assert seen['ref']==seen['b1']
assert read('ref','packets')==read('b1','packets')
checks=[]
for r in cases['ref']:
 a,b=cases['ref'][r],cases['b1'][r]
 eq=a==b
 sameApply=applies['ref'][r]==applies['b1'][r]
 fault=r.split('_')[0] in ['startup','focus','motionGap','stall','blind']
 if not fault:assert eq and sameApply,r
 ba=runstats['ref'][r];bb=runstats['b1'][r]
 checks.append(dict(run=r,same_apply=sameApply,same_emit_cancel=eq,ref_stop=ba['stops'],b1_stop=bb['stops'],ref_cancels=ba['cancels'],b1_cancels=bb['cancels'],ref_emits=ba['emits'],b1_emits=bb['emits'],b1_gate_zero=bb['gate_zero'],b1_inhibit=bb['inhibits'],b1_arms=bb['arms'],b1_clears=bb['clears'],b1_heartbeats=bb['heartbeats']))
for key,table in [('comparison',checks),('summary',summaries),('scenes',detail),('peaks',occ),('udp-timing',wire),('workload-timing',timing)]:save(key,table)
print('42 paired runs, 32 without motion or lifecycle interruption. All 32 matched exact apply, emit and cancel sequences.')
print('Differing API streams:',[x['run'] for x in checks if not x['same_emit_cancel']])
print('Healthy 60 Hz samples:',[x for x in summaries if x['build']=='b1' and x['run'].startswith('match_60')])
