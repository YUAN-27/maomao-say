package cc.puff.kitten;
import android.app.*;
import android.content.Intent;
import android.os.*;
import android.graphics.Bitmap;
import android.view.*;
import android.net.Uri;
import java.io.*;
import java.util.*;

public class AppCheck extends Instrumentation {
    public void onCreate(Bundle args) { super.onCreate(args); start(); }
    static void check(boolean ok,String message) { if (!ok) throw new AssertionError(message); }
    public void onStart() {
        Bundle result=new Bundle();
        try {
            Intent launch=new Intent(getTargetContext(), MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            MainActivity app=(MainActivity)startActivitySync(launch);
            for (int i=0;app.speech==null && i<100;i++) SystemClock.sleep(100);
            check(app.speech!=null,"load");
            waitForIdleSync();
            runOnMainSync(()->{
                app.bubbles.clear();
                app.bubbles.add(new Speech.Bubble(Speech.EXAMPLE,180,97));
                app.index=0;app.bind();
            });
            SystemClock.sleep(650);
            capture("screen.png");
            runOnMainSync(()->app.play.performClick());
            SystemClock.sleep(550);
            check(app.player!=null && app.player.getPlaybackHeadPosition()>0,"audio clock");
            runOnMainSync(()->{
                app.stop();
                app.input.setText("你好呀！\n我想吃小鱼干。");
                app.add();
                app.input.setText("今天也要开心。");
                int w=app.stage.getWidth();
                Speech.Bubble b=app.bubbles.get(1);
                float x=w*b.x/576, y=w*b.y/576;
                for(int action:new int[]{0,2,1}){
                    MotionEvent event=MotionEvent.obtain(0,0,action,x+(action==0?0:40),y,0);
                    app.stage.onTouchEvent(event);event.recycle();
                }
                check(Math.abs(b.x-(x+40)*576/w)<1,"drag delta");
                app.hideKeyboard();
            });
            check(app.bubbles.size()==2,"added bubble");
            Speech.Movie custom=app.speech.prepare(app.bubbles);
            check(custom.pages.size()==3,"custom");
            result.putString("custom",app.publish(custom).toString());
            runOnMainSync(()->{
                app.remove();
                app.resetHint();
                app.input.setText(Speech.EXAMPLE);
                app.input.setSelection(0);
            });
            check(app.bubbles.size()==1,"delete");
            Speech.Movie m=app.speech.prepare(app.bubbles);
            result.putString("default",app.publish(m).toString());
            result.putString("status","PASS");
            finish(Activity.RESULT_OK,result);
        } catch(Throwable error){
            result.putString("error",android.util.Log.getStackTraceString(error));
            finish(Activity.RESULT_CANCELED,result);
        }
    }
    private void capture(String name) throws Exception {
        Bitmap screen=getUiAutomation().takeScreenshot();
        try(OutputStream out=new FileOutputStream(new File(getTargetContext().getExternalFilesDir(null),name))) {
            screen.compress(Bitmap.CompressFormat.PNG,100,out);
        }
    }
}
