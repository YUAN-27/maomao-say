package cc.puff.kitten;

import android.content.res.AssetManager;
import android.graphics.*;
import android.text.*;
import java.io.*;
import java.util.*;

final class Picture {
    static final int SIDE=576;
    final Bitmap cat, frame;
    Bitmap character;
    final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    final Path mask=new Path();
    final TextPaint letters=new TextPaint(Paint.ANTI_ALIAS_FLAG);
    float bgScale=1f, bgOffsetX=0f, bgOffsetY=0f;
    float charX=SIDE/2f, charY=390f, charScale=1f;
    boolean charFlip=false;

    Picture(AssetManager assets) throws IOException {
        this(assets, null, null, null);
    }
    Picture(AssetManager assets, File customBg) throws IOException {
        this(assets, customBg, null, null);
    }
    Picture(AssetManager assets, File customBg, File customChar, String charPreset) throws IOException {
        try (InputStream in=assets.open("kitten.png"); InputStream original=assets.open("frame.png")) {
            Bitmap loaded=null;
            if (customBg!=null && customBg.isFile()) {
                loaded=BitmapFactory.decodeFile(customBg.getPath());
            }
            cat=loaded!=null ? loaded : BitmapFactory.decodeStream(in);
            frame=BitmapFactory.decodeStream(original);
        }
        loadCharacter(assets, customChar, charPreset);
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

    void loadCharacter(AssetManager assets, File customChar, String charPreset) {
        character=null;
        if (charPreset!=null && !charPreset.isEmpty()) {
            try (InputStream in=assets.open("chars/"+charPreset)) {
                character=BitmapFactory.decodeStream(in);
            } catch (IOException ignored) {}
        }
        if (character==null && customChar!=null && customChar.isFile()) {
            character=BitmapFactory.decodeFile(customChar.getPath());
        }
    }
    void setCharacterTransform(float x, float y, float scale, boolean flip) {
        charX=Math.max(40,Math.min(SIDE-40,x));
        charY=Math.max(40,Math.min(SIDE-20,y));
        charScale=Math.max(0.3f,Math.min(2.4f,scale));
        charFlip=flip;
    }
    private float[] charDrawSize() {
        if (character==null) return new float[]{0,0};
        float bw=character.getWidth(), bh=character.getHeight();
        float base=260f/Math.max(1f,Math.max(bw,bh));
        return new float[]{bw*base*charScale, bh*base*charScale};
    }
    boolean hitCharacter(float x, float y) {
        if (character==null) return false;
        float[] sz=charDrawSize();
        return Math.abs(x-charX)<sz[0]/2f && Math.abs(y-charY)<sz[1]/2f;
    }
    void characterLayer(Canvas canvas, int sample) {
        if (character==null) return;
        double clock=sample/(double)Speech.RATE;
        float dy=(float)(2.4*Math.sin(clock*1.9));
        float[] sz=charDrawSize();
        canvas.save();
        canvas.translate(charX,charY+dy);
        if (charFlip) canvas.scale(-1f,1f);
        canvas.drawBitmap(character,null,new RectF(-sz[0]/2f,-sz[1]/2f,sz[0]/2f,sz[1]/2f),ink);
        canvas.restore();
    }
    void setBackgroundTransform(float scale, float ox, float oy) {
        bgScale=Math.max(1f,Math.min(3f,scale));
        float maxShift=(SIDE*(bgScale-1f))/2f;
        bgOffsetX=Math.max(-maxShift,Math.min(maxShift,ox));
        bgOffsetY=Math.max(-maxShift,Math.min(maxShift,oy));
    }
    void background(Canvas canvas) {
        int bw=cat.getWidth(), bh=cat.getHeight();
        int crop=Math.min(bw,bh);
        int left=(bw-crop)/2, top=(bh-crop)/2;
        canvas.save();
        canvas.translate(SIDE/2f+bgOffsetX,SIDE/2f+bgOffsetY);
        canvas.scale(bgScale,bgScale);
        canvas.translate(-SIDE/2f,-SIDE/2f);
        canvas.drawBitmap(cat,new Rect(left,top,left+crop,top+crop),new Rect(0,0,SIDE,SIDE),ink);
        canvas.restore();
    }
    void bubble(Canvas canvas,Speech.Bubble b,String text,int sample) {
        double clock=sample/(double) Speech.RATE;
        float dx=(float)(-5+5*Math.cos(clock*1.17));
        float dy=(float)(11*(1-Math.cos(clock*1.16))+3*Math.sin(clock*2.8));
        float sc=Math.max(0.65f,Math.min(1.5f,b.scale));
        canvas.save();
        canvas.translate(b.x+dx,b.y+dy);
        canvas.scale(sc,sc);
        // Draw balloon (optionally mirrored horizontally so the tail flips left).
        canvas.save();
        if (b.flip) canvas.scale(-1f,1f);
        canvas.translate(-180,-97);
        canvas.save();
        canvas.clipPath(mask);
        canvas.drawBitmap(frame,0,0,ink);
        canvas.restore();
        canvas.restore();
        if (!text.isEmpty()) {
            StaticLayout layout=null;
            float size=17.5f;
            for (; size>=12.5f; size-=1f) {
                letters.setTextSize(size);
                layout=StaticLayout.Builder.obtain(text,0,text.length(),letters,145)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false)
                    .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE).setLineSpacing(1,1)
                    .build();
                if (layout.getHeight()<=86) break;
            }
            canvas.translate(-72.5f,-3-layout.getHeight()/2f);
            layout.draw(canvas);
        }
        canvas.restore();
    }
    void draw(Canvas canvas,Speech.Movie movie,int sample) {
        background(canvas);
        characterLayer(canvas,sample);
        Speech.Page page=movie.at(sample);
        bubble(canvas,page.bubble,page.shown(sample),sample);
    }
}
