"""Build disposable source sets for deterministic tracing. Never edit a checkout or ship probes."""
import sys,pathlib,subprocess,shutil,zipfile,io
root=pathlib.Path(__file__).resolve().parents[2]
here=pathlib.Path(__file__).resolve().parent
tag,op=sys.argv[1:]
dest=pathlib.Path(op).resolve()
if dest.exists():raise SystemExit("Choose a new destination")
src=pathlib.Path('android/app/src/main/java/dev/apexrelay')
test=pathlib.Path('android/app/src/test/java/dev/apexrelay')
with zipfile.ZipFile(io.BytesIO(subprocess.check_output(['git','archive','--format=zip',tag,'android'],cwd=root))) as z:
 z.extractall(dest)
b1=(dest/src/'MotionSource.java').read_text().find('boolean armed()')>=0
for name in ['Link','MainActivity','MotionSource','Haptics']:
 p=dest/src/(name+'.java')
 s=p.read_text()
 for old,new in [('System.nanoTime()','Probe.ns()'),('SystemClock.elapsedRealtimeNanos()','Probe.ns()'),('SystemClock.elapsedRealtime()','Probe.ms()'),('SystemClock.uptimeMillis()','Probe.ms()')]:
  s=s.replace(old,new)
 if name=='Haptics':
  s=s.replace('void stop() {','void stop() { Probe.stop(last);').replace('motor.cancel();','Probe.cancel(motor);')
  s=s.replace('void apply(int value, int gain) {','void apply(int value, int gain) { Probe.apply(value,gain,next,until,last);')
  s=s.replace('motor.vibrate(', 'Probe.emit(motor, ')
 if name=='MotionSource' and b1:
  s=s.replace('private void inhibit() {','private void inhibit() { Probe.inhibits++;').replace('private void arm() {','private void arm() { Probe.arms++;')
  s=s.replace('private void heartbeat() {','private void heartbeat() { Probe.pulses++;')
 if name=='MainActivity' and b1:s=s.replace('void clearControls() {','void clearControls() { Probe.clears++;')
 p.write_text(s)
shutil.copy(here/'Probe.java',dest/src)
p=dest/test/'ReplayTest.java'
p.write_text((here/'ReplayTest.java').read_text().replace('/*ARMED*/ true','a.motion.armed()' if b1 else 'true').replace('/*WARN*/ "none"','String.valueOf(a.motion.warning())' if b1 else '"none"'))
print(tag,subprocess.check_output(['git','rev-parse',tag],cwd=root,text=True).strip(),dest)
