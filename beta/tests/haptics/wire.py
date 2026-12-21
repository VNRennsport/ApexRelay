"""Run in isolation on Linux. Loopback addresses 127.0.0.1 and .2, UDP 40193."""
import json,tempfile,subprocess as sp,os,sys,pathlib,shutil
here=pathlib.Path(__file__).resolve().parent
root=here.parents[1]
output=pathlib.Path(sys.argv[1]).resolve()
for name,tag in [('ref','b0-verified'),('b1','b1-checkpoint')]:
 out=output/name
 out.mkdir(parents=True,exist_ok=True)
 with tempfile.TemporaryDirectory() as path:
  d=pathlib.Path(path)
  for file in ['Link','UsbTether','UsbPairing']:
   s=sp.check_output(['git','show',tag+':android/app/src/main/java/dev/apexrelay/'+file+'.java'],cwd=root,text=True)
   s=s.replace('udp.receive(rx);','udp.receive(rx); LiveReceiver.arrived=System.nanoTime();').replace('if (!receivedReply) receivedReply = true;', 'LiveReceiver.accepted(seq,state); if (!receivedReply) receivedReply = true;')
   (d/(file+'.java')).write_text(s)
  code=(here/'LiveReceiver.java').read_text()
  if name=='b1':
   code=code.replace('/*INIT*/','Link.Output stream=new Link.Output(base);link.attach(stream);').replace('/*PUBLISH*/','if(!stream.offer(8,now,now+Link.EXPIRY,now+Link.EXPIRY))throw new AssertionError("producer stalled");')
  else:code=code.replace('/*PUBLISH*/','link.publish(8);')
  (d/'LiveReceiver.java').write_text(code)
  sp.run(['javac','-d',d,*d.glob('*.java')],check=True)
  overlay=d/'overlay.json'
  overlay.write_text(json.dumps({'Replace':{str(root/'bridge/haptic_probe_test.go'):str(here/'packet_test.go')}}))
  sp.run(['go','test','-count=1','-overlay',overlay,'-v','-run','^TestWireHaptics$','.'],cwd=root/'bridge',env=dict(os.environ,APEX_WIRE=path),check=True)
  for f in d.glob('*.csv'):shutil.copy2(f,out)
