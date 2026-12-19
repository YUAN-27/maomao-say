package cc.puff.kitten;

import android.content.res.AssetManager;
import android.graphics.*;
import android.text.*;
import java.io.*;
import java.util.*;

final class Picture {
    static final int SIDE=576;
    static final String[] ASPECT_NAMES={"1:1","4:3","3:4","16:9","9:16"};
    static final int[] ASPECT_W={576, 576, 432, 576, 324};
    static final int[] ASPECT_H={576, 432, 576, 324, 576};
    static final int[] EXPORT_W={720, 720, 540, 960, 540};
    static final int[] EXPORT_H={720, 540, 720, 540, 960};
    static final int[] GIF_W={360, 360, 270, 400, 224};
    static final int[] GIF_H={360, 270, 360, 224, 400};
    int aspectIndex=0, canvasW=576, canvasH=576;
    final Bitmap cat, frame;
    Bitmap character;
    final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    final Path mask=new Path();
    final TextPaint letters=new TextPaint(Paint.ANTI_ALIAS_FLAG);
    float bgScale=1f, bgOffsetX=0f, bgOffsetY=0f;
    float charX=SIDE/2f, charY=390f, charScale=1f;
    boolean charFlip=false;
    boolean whiteCanvas=false;
    final Paint outlinePaint=new Paint(Paint.ANTI_ALIAS_FLAG);

    void setAspect(int idx) {
        aspectIndex=Math.max(0,Math.min(ASPECT_NAMES.length-1,idx));
        canvasW=ASPECT_W[aspectIndex];
        canvasH=ASPECT_H[aspectIndex];
        // Re-clamp transforms inside the new canvas bounds.
        setBackgroundTransform(bgScale,bgOffsetX,bgOffsetY);
        setCharacterTransform(charX,charY,charScale,charFlip);
    }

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
        outlinePaint.setStyle(Paint.Style.STROKE);
        outlinePaint.setColor(0x28000000);
        outlinePaint.setStrokeWidth(2.2f);
        outlinePaint.setStrokeJoin(Paint.Join.ROUND);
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
        charX=Math.max(36,Math.min(canvasW-36,x));
        charY=Math.max(36,Math.min(canvasH-20,y));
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
        float maxShiftX=(canvasW*(bgScale-1f))/2f;
        float maxShiftY=(canvasH*(bgScale-1f))/2f;
        // Also allow panning across the cropped overflow when source aspect differs from canvas aspect.
        if (cat!=null) {
            float bw=cat.getWidth(), bh=cat.getHeight();
            if (bw>0 && bh>0) {
                float cover=Math.max(canvasW/bw,canvasH/bh)*bgScale;
                maxShiftX=Math.max(0f,(bw*cover-canvasW)/2f);
                maxShiftY=Math.max(0f,(bh*cover-canvasH)/2f);
            }
        }
        bgOffsetX=Math.max(-maxShiftX,Math.min(maxShiftX,ox));
        bgOffsetY=Math.max(-maxShiftY,Math.min(maxShiftY,oy));
    }
    void background(Canvas canvas) {
        if (whiteCanvas) {
            canvas.drawColor(Color.WHITE);
            return;
        }
        float bw=cat.getWidth(), bh=cat.getHeight();
        float cover=Math.max(canvasW/Math.max(1f,bw),canvasH/Math.max(1f,bh))*bgScale;
        float dw=bw*cover, dh=bh*cover;
        float left=(canvasW-dw)/2f+bgOffsetX;
        float top=(canvasH-dh)/2f+bgOffsetY;
        canvas.drawBitmap(cat,null,new RectF(left,top,left+dw,top+dh),ink);
    }
    void bubble(Canvas canvas,Speech.Bubble b,String text,int sample) {
        double clock=sample/(double) Speech.RATE;
        float dx=(float)(-5+5*Math.cos(clock*1.17));
        float dy=(float)(11*(1-Math.cos(clock*1.16))+3*Math.sin(clock*2.8));
        float sc=Math.max(0.55f,Math.min(1.85f,b.scale));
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
        if (whiteCanvas) canvas.drawPath(mask,outlinePaint);
        canvas.restore();
        if (!text.isEmpty()) {
            StaticLayout layout=null;
            float fs=Math.max(0.7f,Math.min(1.45f,b.fontScale));
            float startSize=17.5f*fs;
            float minSize=Math.max(10f,12.5f*Math.min(1f,fs));
            float size=startSize;
            for (; size>=minSize; size-=1f) {
                letters.setTextSize(size);
                layout=StaticLayout.Builder.obtain(text,0,text.length(),letters,145)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false)
                    .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE).setLineSpacing(1,1)
                    .build();
                if (layout.getHeight()<=92) break;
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
