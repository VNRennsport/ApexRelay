# Derived from Astra replays.py. Apply to a disposable diagnostic copy only.
from pathlib import Path
import sys
here=Path(sys.argv[1])/"android/app/src/test/java/dev/apexrelay"
for variant in ("left","right"):
    s=(here/"ReplayTest.java").read_text()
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
    key=variant.title()
    cls=key+'ReplayTest'
    s=s.replace('public class ReplayTest {','public class '+cls+' {').replace('build/effects','build/'+key)
    (here/(cls+'.java')).write_text(s)
