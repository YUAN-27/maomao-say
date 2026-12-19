package cc.puff.kitten;

import android.graphics.*;
import java.util.*;

/** Lightweight offline background removal for cat character photos (edge flood-fill + feathered alpha). */
final class Cutout {
    static final int MODE_ORIGINAL=0, MODE_LIGHT=1, MODE_STANDARD=2, MODE_STRONG=3;
    static final String[] MODE_NAMES={"原图","轻度","标准","强力"};
    private static final float[] INNER_DIST={0f, 34f, 58f, 88f};
    private static final float[] OUTER_DIST={0f, 62f, 94f, 132f};

    static boolean hasTransparency(Bitmap src) {
        int w=src.getWidth(), h=src.getHeight();
        int step=Math.max(1,Math.min(w,h)/48);
        int total=0, transparent=0;
        for (int y=0;y<h;y+=step) {
            for (int x=0;x<w;x+=step) {
                total++;
                if (Color.alpha(src.getPixel(x,y))<200) transparent++;
            }
        }
        return total>0 && transparent>total*0.02f;
    }

    /** Perceptual weighted RGB distance ("redmean"). */
    private static float colorDist(int c1, int c2) {
        int r1=(c1>>16)&0xff, g1=(c1>>8)&0xff, b1=c1&0xff;
        int r2=(c2>>16)&0xff, g2=(c2>>8)&0xff, b2=c2&0xff;
        int rMean=(r1+r2)/2;
        int dr=r1-r2, dg=g1-g2, db=b1-b2;
        return (float)Math.sqrt((((512+rMean)*dr*dr)>>8) + 4*dg*dg + (((767-rMean)*db*db)>>8));
    }

    private static float minPaletteDist(int c, int[] palette, int count) {
        float best=Float.MAX_VALUE;
        for (int i=0;i<count;i++) {
            float d=colorDist(c,palette[i]);
            if (d<best) best=d;
        }
        return best;
    }

    /** Collect up to ~24 representative border colors so mild gradients/shadows are handled cleanly. */
    private static int[] sampleBorderPalette(int[] px, int w, int h, int[] outCount) {
        int stepX=Math.max(1,w/16), stepY=Math.max(1,h/16);
        int[] raw=new int[(w/stepX+1)*2+(h/stepY+1)*2+8];
        int n=0;
        for (int x=0;x<w;x+=stepX) {
            raw[n++]=px[x];
            raw[n++]=px[(h-1)*w+x];
        }
        for (int y=0;y<h;y+=stepY) {
            raw[n++]=px[y*w];
            raw[n++]=px[y*w+(w-1)];
        }
        int[] pal=new int[24];
        int pc=0;
        for (int i=0;i<n && pc<pal.length;i++) {
            if (pc==0 || minPaletteDist(raw[i],pal,pc)>26f) {
                pal[pc++]=raw[i];
            }
        }
        outCount[0]=pc;
        return pal;
    }

    static Bitmap process(Bitmap src, int mode) {
        if (src==null) return null;
        if (mode==MODE_ORIGINAL || hasTransparency(src)) {
            return trimTransparent(src, false);
        }
        int m=Math.max(1,Math.min(3,mode));
        float inner=INNER_DIST[m], outer=OUTER_DIST[m];
        int w=src.getWidth(), h=src.getHeight();
        if (w<=2 || h<=2) return src;
        int[] px=new int[w*h];
        src.getPixels(px,0,w,0,0,w,h);

        int[] palCount={0};
        int[] palette=sampleBorderPalette(px,w,h,palCount);
        int pc=palCount[0];
        if (pc==0) return src;

        boolean[] visited=new boolean[w*h];
        int[] queue=new int[w*h];
        int head=0, tail=0;

        // Seed flood-fill from all four edges.
        for (int x=0;x<w;x++) {
            int top=x, bot=(h-1)*w+x;
            if (!visited[top] && minPaletteDist(px[top],palette,pc)<outer) { visited[top]=true; queue[tail++]=top; }
            if (!visited[bot] && minPaletteDist(px[bot],palette,pc)<outer) { visited[bot]=true; queue[tail++]=bot; }
        }
        for (int y=1;y<h-1;y++) {
            int left=y*w, right=y*w+(w-1);
            if (!visited[left] && minPaletteDist(px[left],palette,pc)<outer) { visited[left]=true; queue[tail++]=left; }
            if (!visited[right] && minPaletteDist(px[right],palette,pc)<outer) { visited[right]=true; queue[tail++]=right; }
        }

        // 4-connected BFS flood fill through background-colored pixels.
        while (head<tail) {
            int idx=queue[head++];
            int x=idx%w, y=idx/w;
            if (x>0) { int n=idx-1; if (!visited[n] && minPaletteDist(px[n],palette,pc)<outer) { visited[n]=true; queue[tail++]=n; } }
            if (x<w-1) { int n=idx+1; if (!visited[n] && minPaletteDist(px[n],palette,pc)<outer) { visited[n]=true; queue[tail++]=n; } }
            if (y>0) { int n=idx-w; if (!visited[n] && minPaletteDist(px[n],palette,pc)<outer) { visited[n]=true; queue[tail++]=n; } }
            if (y<h-1) { int n=idx+w; if (!visited[n] && minPaletteDist(px[n],palette,pc)<outer) { visited[n]=true; queue[tail++]=n; } }
        }

        // Apply soft feathered alpha to background-connected region.
        for (int i=0;i<px.length;i++) {
            if (!visited[i]) continue;
            float d=minPaletteDist(px[i],palette,pc);
            int origA=(px[i]>>>24)&0xff;
            int newA;
            if (d<=inner) newA=0;
            else newA=Math.min(origA,Math.round(255f*(d-inner)/(outer-inner)));
            px[i]=(newA<<24)|(px[i]&0x00ffffff);
        }

        Bitmap out=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        out.setPixels(px,0,w,0,0,w,h);
        return trimTransparent(out,true);
    }

    /** Crop excessive empty transparent borders so hit-testing and scaling feel natural. */
    static Bitmap trimTransparent(Bitmap src, boolean recycleSrc) {
        int w=src.getWidth(), h=src.getHeight();
        int[] px=new int[w*h];
        src.getPixels(px,0,w,0,0,w,h);
        int minX=w, minY=h, maxX=-1, maxY=-1;
        for (int y=0;y<h;y++) {
            int row=y*w;
            for (int x=0;x<w;x++) {
                if (((px[row+x]>>>24)&0xff)>16) {
                    if (x<minX) minX=x;
                    if (x>maxX) maxX=x;
                    if (y<minY) minY=y;
                    if (y>maxY) maxY=y;
                }
            }
        }
        if (maxX<minX || maxY<minY) return src;
        int pad=4;
        minX=Math.max(0,minX-pad); minY=Math.max(0,minY-pad);
        maxX=Math.min(w-1,maxX+pad); maxY=Math.min(h-1,maxY+pad);
        int cw=maxX-minX+1, ch=maxY-minY+1;
        if (cw==w && ch==h) return src;
        Bitmap cropped=Bitmap.createBitmap(src,minX,minY,cw,ch);
        if (recycleSrc && cropped!=src) src.recycle();
        return cropped;
    }

    /** Downscale large photos so matting stays fast and crisp on mobile. */
    static Bitmap fitMaxSide(Bitmap src, int maxSide) {
        int w=src.getWidth(), h=src.getHeight();
        int longest=Math.max(w,h);
        if (longest<=maxSide) return src;
        float ratio=maxSide/(float)longest;
        int nw=Math.max(1,Math.round(w*ratio)), nh=Math.max(1,Math.round(h*ratio));
        Bitmap scaled=Bitmap.createScaledBitmap(src,nw,nh,true);
        if (scaled!=src) src.recycle();
        return scaled;
    }

    /** Checkerboard background drawable for previewing transparent cutouts cleanly. */
    static Bitmap checkerboard(int size, int cell) {
        Bitmap bmp=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(bmp);
        Paint p=new Paint();
        for (int y=0;y<size;y+=cell) {
            for (int x=0;x<size;x+=cell) {
                p.setColor(((x/cell+y/cell)&1)==0 ? 0xffededf0 : 0xffd2d4da);
                c.drawRect(x,y,x+cell,y+cell,p);
            }
        }
        return bmp;
    }
}
