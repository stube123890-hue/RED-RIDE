package dev.redride;

import static org.junit.Assert.*;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w360dp-h760dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ScreenSmoke {
    private MainActivity activity;
    private final ArrayList<TextView> labels=new ArrayList<>();

    private void list(View v) {
        if(v.getVisibility()!=View.VISIBLE) return;
        if(v instanceof TextView) labels.add((TextView)v);
        if(v instanceof ViewGroup g)
            for(int j=0;j<g.getChildCount();j++) list(g.getChildAt(j));
    }
    private TextView text(String s) {
        labels.clear();
        list(activity.getWindow().getDecorView());
        for(TextView v:labels) if(s.contentEquals(v.getText())) return v;
        fail("Missing "+s+" in "+labels.stream().map(x->x.getText().toString()).toList());
        return null;
    }
    private void dump(String name) throws Exception {
        // Allow the same traversal and insets pass a phone would schedule after a click.
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
            .idleFor(java.time.Duration.ofMillis(180));
        View view=activity.findViewById(android.R.id.content);
        int w=720,h=1520;
        view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
                     View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
        view.layout(0,0,w,h);
        Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(b));
        try(var file=new FileOutputStream(new File("build/"+name+".png"))) {
            assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,file));
        }
        int accents=0;
        for(int x=0;x<w;x+=8) for(int y=0;y<h;y+=8) {
            int pixel=b.getPixel(x,y);
            if(android.graphics.Color.red(pixel)>160 && android.graphics.Color.blue(pixel)<120) accents++;
        }
        b.recycle();
        assertTrue(name+" should show the red primary action",accents>60);
    }
    @Test public void navigation() throws Exception {
        try(var controller=Robolectric.buildActivity(MainActivity.class).setup()) {
            activity=controller.get();
            assertTrue(text("Ask only").isEnabled());
            dump("home");
            assertTrue(text("Models").performClick());
            assertTrue(text("Import file").isEnabled());
            dump("local");
            assertTrue(text("Test").performClick());
            assertNotNull(text("Install or import a model to continue."));
            assertTrue(text("DeepSeek").performClick());
            assertNotNull(text("deepseek-flash"));
            dump("api");
            assertTrue(text("Use model").performClick());
            assertNotNull(text("Enter a valid API key for this server."));
            assertTrue(text("Gemini").performClick());
            assertNotNull(text("gemini-helium"));
            assertTrue(text("OpenRouter").performClick());
            assertNotNull(text("openrouter/free"));
            assertTrue(text("Custom API").performClick());
            assertTrue(text("Use model").performClick());
            assertNotNull(text("Enter the full server address."));
            assertTrue(text("Local server").performClick());
            assertNotNull(text("local-model"));
            assertTrue(text("Use model").performClick());
            assertTrue(text("Start ride").isEnabled());
            assertNotNull(text("Local server"));
            dump("configured");
        }
    }
}
