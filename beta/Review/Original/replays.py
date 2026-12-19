"""Run the supplied prepare.py fixture generator from extracted trees, no Git tags required.
Use an empty current directory containing b1/, b2/, and ref/ApexRelay/. Production inputs read only.
"""
from pathlib import Path
import sys,io,runpy,subprocess,zipfile
from unittest.mock import patch
GEN=Path('b2/tests/haptics/prepare.py').resolve()
def archive(root):
    z=io.BytesIO()
    with zipfile.ZipFile(z,'w') as f:
        for p in (root/'android').rglob('*'):
            if p.is_file() and 'build' not in p.parts and '.gradle' not in p.parts:f.write(p,p.relative_to(root))
    def read(cmd,**kw):
        if cmd[1]=='archive':return z.getvalue()
        if cmd[1]=='rev-parse':return 'local-snapshot'
        raise Exception(cmd)
    return read
for name in ('ref','b1','b2'):
    for variant in (['base'] if name=='ref' else ['base','left','right']):
        root=Path('ref/ApexRelay' if name=='ref' else name)
        dest=Path('fx-'+name+'-'+variant)
        sys.argv=[str(GEN),name,str(dest)]
        with patch('subprocess.check_output',archive(root)):runpy.run_path(str(GEN),run_name='__main__')
        if variant=='base':continue
        f=dest/'android/app/src/test/java/dev/apexrelay/ReplayTest.java'
        # Additional diagnostic tests only, variants are independent of the historical datasets.
        s=f.read_text()
        method="""
  static void touchBoth(View page,int step,boolean reverse) {
    int n=step==0||step==4?1:2;
    MotionEvent.PointerProperties[] pp=new MotionEvent.PointerProperties[n];
    MotionEvent.PointerCoords[] cc=new MotionEvent.PointerCoords[n];
    for(int i=0;i<n;i++){
      boolean first=(i==0)^(step==2);
      boolean left=first^reverse;
      pp[i]=new MotionEvent.PointerProperties();
      pp[i].id=left?12:5;pp[i].toolType=MotionEvent.TOOL_TYPE_FINGER;
      cc[i]=new MotionEvent.PointerCoords();
      cc[i].x=left?55:345;
      cc[i].y=step<2?20:153;
    }
    int act=new int[]{0,5|(1<<8),2,6|(1<<8),1}[step];
    MotionEvent e=MotionEvent.obtain(10100,Probe.ms(),act,n,pp,cc,0,0,1,1,0,0,
        InputDevice.SOURCE_TOUCHSCREEN,0);
    assertTrue(page.onTouchEvent(e));e.recycle();
  }
"""
        s=s.replace('  private void trial(',method+'  private void trial(')
        needle='          samples++;'
        assert s.count(needle)==1
        s=s.replace(needle,needle+"""
          if(!fault) {
            int step=us==100000?0:us==110000?1:us==120000?2:us==6100000?3:us==6200000?4:-1;
            if(step>=0)touchBoth(page,step,REVERSE);
            if(us>=120000 && us<6100000)assertTrue(a.drive.brake>.5f && a.drive.gas>.5f);
            if(us>=6200000)assertEquals(0f,a.drive.brake+a.drive.gas,0f);
          }""".replace("REVERSE",str(variant=='right').lower()))
        f.write_text(s)
