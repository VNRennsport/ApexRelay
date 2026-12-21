from pathlib import Path
import subprocess as sp,sys,tempfile
here=Path(__file__).resolve().parent
for tag,name in [('b0-verified','ref'),('b1-checkpoint','b1')]:
 with tempfile.TemporaryDirectory() as tmp:
  d=Path(tmp)
  for f in ['Link.java','UsbPairing.java','UsbTether.java']:
   (d/f).write_bytes(sp.check_output(['git','show',tag+':android/app/src/main/java/dev/apexrelay/'+f],cwd=here))
  s=(here/'PublishCost.java').read_text()
  if name=='ref':s=s.replace('/*PUBLISH*/','link.publish(i);')
  else:s=s.replace('/*INIT*/','Link.Output out=new Link.Output(System.nanoTime());').replace('/*PUBLISH*/','long now=System.nanoTime();if(!out.active(now)||!out.offer(i,now,now+Link.EXPIRY,now+Link.EXPIRY))throw new AssertionError();link.attach(out);')
  (d/'PublishCost.java').write_text(s)
  sp.run(['javac','-d',d,*d.glob('*.java')],check=True)
  file=Path(sys.argv[1])/name/'publish-cost.csv'
  with file.open('w') as log:sp.run(['java','-cp',d,'dev.apexrelay.PublishCost'],check=True,stdout=log)
