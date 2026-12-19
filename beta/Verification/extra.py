"""Create two extra clocked test classes ONLY inside the disposable replay copy."""
import sys
from pathlib import Path
here=Path(sys.argv[1])/'android/app/src/test/java/dev/apexrelay'
src=(here/'ReplayTest.java').read_text()
helper="""
  // While the regular sensor and feedback scripts run, hold and move two pedals.
  private void touch(View view,long down,int action,float y,boolean two){
    int count=two?2:1;
    MotionEvent.PointerProperties[] props=new MotionEvent.PointerProperties[count];
    MotionEvent.PointerCoords[] coords=new MotionEvent.PointerCoords[count];
    for(int k=0;k<count;k++) {
      props[k]=new MotionEvent.PointerProperties();
      props[k].id=k==0?23:4;
      coords[k]=new MotionEvent.PointerCoords();
      coords[k].x=k==0?330:70;
      coords[k].y=y;
    }
    MotionEvent e=MotionEvent.obtain(down,Probe.ms(),action,count,props,coords,0,0,1,1,0,0,0,0);
    try{assertTrue(view.onTouchEvent(e));}finally{e.recycle();}
  }
"""
moves="""
        if (!fault && us>=100000 && us<6500000) {
          if (held<0) {
            held=Probe.ms();
            touch(page,held,MotionEvent.ACTION_DOWN,120,false);
            touch(page,held,MotionEvent.ACTION_POINTER_DOWN|(1<<8),120,true);
          }
          touch(page,held,MotionEvent.ACTION_MOVE,(float)(75+10*Math.sin(us/60000.)),true);
          assertTrue(a.drive.gas>0 && a.drive.brake>0);
        } else if (held>=0) {
          touch(page,held,MotionEvent.ACTION_CANCEL,80,true);
          assertEquals(0f,a.drive.gas+a.drive.brake,0f);
          held=-1;
        }
"""
for key in ('Full','Dash'):
 cls=key+'PedalReplayTest'
 s=src.replace('public class ReplayTest {','public class '+cls+' {'+helper)
 s=s.replace('build/effects','build/'+key).replace('int lastAt =','long held=-1; int lastAt =')
 s=s.replace('        Probe.begin();',moves+'        Probe.begin();')
 if key=='Dash':s=s.replace('a.drive.full = true;', 'a.drive.full = false;')
 assert 'touch(page,' in s and 'long held' in s
 (here/(cls+'.java')).write_text(s)
