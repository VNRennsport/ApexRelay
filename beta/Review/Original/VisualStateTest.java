package dev.apexrelay;
import static org.junit.Assert.*;
import android.view.*;
import android.graphics.*;
import java.io.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,qualifiers="w800dp-h400dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class VisualStateTest {
  @Test public void twoKnownAges() throws Exception {
    MainActivity a=Robolectric.buildActivity(MainActivity.class).setup().get();
    Link startup=a.link;
    try{
      a.drive.full=false;a.play();
      View v=((ViewGroup)a.findViewById(android.R.id.content)).getChildAt(0);
      a.link=new Link("123456",null,null);
      a.drive.steering=.55f;a.drive.gas=.78f;a.drive.brake=.15f;
      a.drive.touch=true;
      v.measure(View.MeasureSpec.makeMeasureSpec(800,1073741824),View.MeasureSpec.makeMeasureSpec(400,1073741824));
      v.layout(0,0,800,400);
      Bitmap b=Bitmap.createBitmap(800,400,Bitmap.Config.ARGB_8888);
      Canvas c=new Canvas(b);
      v.draw(c);
      for(int age:new int[]{0,220}){
        a.link.state=new Link.State(System.nanoTime()-age*Link.MS,155,1,3,6,"192.168.42.101");
        v.draw(c);assertEquals(age==0,a.link.state.live());
        File path=new File("build/screens");path.mkdirs();
        try(FileOutputStream out=new FileOutputStream(new File(path,"age"+age+".png"))){
          assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,out));
        }
      }
    }finally{if(startup!=null)startup.close();if(a.link!=null)a.link.close();}
  }
}
