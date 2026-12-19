package cc.puff.kitten;

import android.content.res.AssetManager;
import android.graphics.*;
import android.text.*;
import java.io.*;
import java.util.*;

final class Picture {
    static final int SIDE=576;
    final Bitmap cat, frame;
    final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    final Path mask=new Path();
    final TextPaint letters=new TextPaint(Paint.ANTI_ALIAS_FLAG);

    Picture(AssetManager assets) throws IOException {
        this(assets, null);
    }
    Picture(AssetManager assets, File customBg) throws IOException {
        try (InputStream in=assets.open("kitten.png"); InputStream original=assets.open("frame.png")) {
            Bitmap loaded=null;
            if (customBg!=null && customBg.isFile()) {
                loaded=BitmapFactory.decodeFile(customBg.getPath());
            }
            cat=loaded!=null ? loaded : BitmapFactory.decodeStream(in);
            frame=BitmapFactory.decodeStream(original);
        }
        // Inside contour of the empty balloon in frame zero, in source coordinates.
        mask.moveTo(85,96);
        mask.lineTo(88,81); mask.lineTo(99,59); mask.lineTo(116,43);
        mask.lineTo(137,33); mask.lineTo(161,26); mask.lineTo(189,25);
        mask.lineTo(213,30); mask.lineTo(235,38); mask.lineTo(251,49);
        mask.lineTo(266,69); mask.lineTo(274,92); mask.lineTo(272,112);
        mask.lineTo(262,131); mask.lineTo(246,147); mask.lineTo(226,159);
        mask.quadTo(225,178,248,194); mask.lineTo(247,196);
        mask.quadTo(219,199,190,169);
        mask.lineTo(163,168); mask.lineTo(139,162); mask.lineTo(115,151);
        mask.lineTo(99,134); mask.lineTo(89,117); mask.close();
        letters.setColor(0xff161418);
        letters.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        letters.setTextSize(17.5f);
        letters.setFakeBoldText(true);
    }

    void background(Canvas canvas) {
        int bw=cat.getWidth(), bh=cat.getHeight();
        int crop=Math.min(bw,bh);
        int left=(bw-crop)/2, top=(bh-crop)/2;
        canvas.drawBitmap(cat,new Rect(left,top,left+crop,top+crop),new Rect(0,0,SIDE,SIDE),ink);
    }
    void bubble(Canvas canvas,Speech.Bubble b,String text,int sample) {
        double clock=sample/(double) Speech.RATE;
        float dx=(float)(-5+5*Math.cos(clock*1.17));
        float dy=(float)(11*(1-Math.cos(clock*1.16))+3*Math.sin(clock*2.8));
        canvas.save();
        canvas.translate(b.x+dx-180,b.y+dy-97);
        canvas.save();
        canvas.clipPath(mask);
        canvas.drawBitmap(frame,0,0,ink);
        canvas.restore();
        if (!text.isEmpty()) {
            StaticLayout layout=StaticLayout.Builder.obtain(text,0,text.length(),letters,147)
                .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false)
                .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE).setLineSpacing(1,1)
                .build();
            canvas.translate(180-73.5f,94-layout.getHeight()/2f);
            layout.draw(canvas);
        }
        canvas.restore();
    }
    void draw(Canvas canvas,Speech.Movie movie,int sample) {
        background(canvas);
        Speech.Page page=movie.at(sample);
        bubble(canvas,page.bubble,page.shown(sample),sample);
    }
}
