package cc.puff.kitten;

import android.graphics.*;
import android.media.*;
import android.opengl.*;
import android.view.Surface;
import java.io.*;
import java.nio.*;
import java.util.*;
import java.util.function.IntConsumer;
import static android.media.MediaCodec.*;
import static android.opengl.EGL14.*;

/** Offline H.264/AAC. Both presentation timestamps derive from the same PCM sample index. */
final class Exporter {
    static final int FPS=30, SIDE=720;
    static final int SAMPLES=Speech.RATE/FPS;
    private final MediaMuxer mux;
    private final List<byte[]> sound=new ArrayList<>();
    private static final int AAC_FRAME=1024;
    private int priming;
    private int videoTrack=-1,audioTrack=-1;

    Exporter(File path) throws IOException {
        mux=new MediaMuxer(path.getPath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
    }
    private boolean drain(MediaCodec codec,boolean video,boolean waiting) throws IOException {
        BufferInfo info=new BufferInfo();
        int slot=codec.dequeueOutputBuffer(info,waiting?10000:0);
        if (slot==INFO_OUTPUT_FORMAT_CHANGED) {
            if (video) {
                videoTrack=mux.addTrack(codec.getOutputFormat());
                mux.start();
            } else {
                MediaFormat format=codec.getOutputFormat();
                // Android's software AAC-LC encoder adds two silent access units.
                // Prefer the encoder's own declared delay when one is provided.
                String name=codec.getName().toLowerCase(Locale.ROOT);
                int defaultDelay=name.startsWith("c2.android.") || name.startsWith("omx.google.") ? 2048 : 0;
                int delay=format.getInteger(MediaFormat.KEY_ENCODER_DELAY,defaultDelay);
                priming=Math.max(0,Math.round(delay/(float)AAC_FRAME));
                format.setInteger(MediaFormat.KEY_ENCODER_DELAY,0);
                audioTrack=mux.addTrack(format);
            }
        } else if (slot>=0) {
            ByteBuffer out=codec.getOutputBuffer(slot);
            if (info.size>0 && (info.flags&BUFFER_FLAG_CODEC_CONFIG)==0) {
                if (video) mux.writeSampleData(videoTrack,out,info);
                else {
                    byte[] packet=new byte[info.size];
                    out.position(info.offset);
                    out.get(packet);
                    sound.add(packet);
                }
            }
            codec.releaseOutputBuffer(slot,false);
            return (info.flags&BUFFER_FLAG_END_OF_STREAM)!=0;
        }
        return false;
    }
    private void finish(MediaCodec codec,boolean video) throws IOException {
        long end=System.nanoTime()+15000000000L;
        while (!drain(codec,video,true)) {
            if (System.nanoTime()>end) throw new IOException("编码超时");
        }
    }
    private void audio(byte[] pcm) throws IOException {
        MediaFormat format=MediaFormat.createAudioFormat("audio/mp4a-latm",Speech.RATE,1);
        format.setInteger(MediaFormat.KEY_AAC_PROFILE,MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        format.setInteger(MediaFormat.KEY_BIT_RATE,64000);
        MediaCodec encoder;
        try { encoder=MediaCodec.createByCodecName("c2.android.aac.encoder"); }
        catch(IOException | IllegalArgumentException e) {encoder=MediaCodec.createEncoderByType("audio/mp4a-latm");}
        pcm=Arrays.copyOf(pcm,pcm.length+AAC_FRAME*8);
        try {
            encoder.configure(format,null,null,CONFIGURE_FLAG_ENCODE);
            encoder.start();
            int offset=0;
            while (true) {
                int slot=encoder.dequeueInputBuffer(10000);
                if (slot>=0) {
                    ByteBuffer input=encoder.getInputBuffer(slot);
                    int size=Math.min(pcm.length-offset,input.remaining());
                    input.put(pcm,offset,size);
                    encoder.queueInputBuffer(slot,0,size,offset*500000L/Speech.RATE,size==0?BUFFER_FLAG_END_OF_STREAM:0);
                    if (size==0) break;
                    offset+=size;
                }
                drain(encoder,false,false);
            }
            finish(encoder,false);
        } finally { encoder.release(); }
    }

    void write(Picture picture,Speech.Movie movie,IntConsumer progress) throws IOException {
        try {
            int outW=Picture.EXPORT_W[picture.aspectIndex];
            int outH=Picture.EXPORT_H[picture.aspectIndex];
            audio(movie.pcm);
            MediaFormat format=MediaFormat.createVideoFormat("video/avc",outW,outH);
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
            format.setInteger(MediaFormat.KEY_FRAME_RATE,FPS);
            format.setInteger(MediaFormat.KEY_BIT_RATE,3200000);
            format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL,1);
            MediaCodec codec=MediaCodec.createEncoderByType("video/avc");
            try {
                codec.configure(format,null,null,CONFIGURE_FLAG_ENCODE);
                Surface surface=codec.createInputSurface();
                try (Frames frames=new Frames(surface,outW,outH,picture.canvasW,picture.canvasH)) {
                    codec.start();
                    int n=(movie.samples()+SAMPLES-1)/SAMPLES;
                    for (int i=0;i<n;i++) {
                        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                        drain(codec,true,false);
                        frames.send(picture,movie,i);
                        progress.accept((i+1)*98/n);
                    }
                    codec.signalEndOfInputStream();
                    finish(codec,true);
                } finally { surface.release(); }
            } finally { codec.release(); }
            if (videoTrack<0 || sound.isEmpty()) throw new IOException("未生成完整的音视频轨道");
            int packets=Math.round(movie.samples()/(float)AAC_FRAME);
            if (sound.size()<priming+packets) throw new IOException("音频编码不完整");
            for (int i=0;i<packets;i++) {
                byte[] data=sound.get(i+priming);
                BufferInfo info=new BufferInfo();
                info.set(0,data.length,i*1000000L*AAC_FRAME/Speech.RATE,BUFFER_FLAG_KEY_FRAME);
                mux.writeSampleData(audioTrack,ByteBuffer.wrap(data),info);
            }
            mux.stop();
        } finally { mux.release(); }
    }

    /** Upload the same Android Canvas as preview to the encoder's EGL surface. */
    private static final class Frames implements AutoCloseable {
        final EGLDisplay display=eglGetDisplay(EGL_DEFAULT_DISPLAY);
        final EGLContext context;
        final EGLSurface window;
        final Bitmap bitmap;
        final Canvas canvas;
        final FloatBuffer vertices=buffer(-1,1,-1,-1,1,1,1,-1);
        final FloatBuffer tex=buffer(0,0,0,1,1,0,1,1);
        static FloatBuffer buffer(float... points) {
            FloatBuffer b=ByteBuffer.allocateDirect(points.length*4).order(ByteOrder.nativeOrder()).asFloatBuffer();
            b.put(points).rewind();
            return b;
        }
        Frames(Surface target,int outW,int outH,int srcW,int srcH) throws IOException {
            bitmap=Bitmap.createBitmap(outW,outH,Bitmap.Config.ARGB_8888);
            canvas=new Canvas(bitmap);
            int[] version=new int[2],count=new int[1];
            EGLConfig[] configs=new EGLConfig[1];
            int[] options={EGL_RED_SIZE,8,EGL_GREEN_SIZE,8,EGL_BLUE_SIZE,8,EGL_RENDERABLE_TYPE,EGL_OPENGL_ES_BIT,
                    EGL_SURFACE_TYPE,EGL_WINDOW_BIT,0x3142,1,EGL_NONE};
            if (!eglInitialize(display,version,0,version,1) ||
                !eglChooseConfig(display,options,0,configs,0,1,count,0) || count[0]==0)
                throw new IOException("设备不支持视频渲染");
            context=eglCreateContext(display,configs[0],EGL_NO_CONTEXT,new int[]{EGL_CONTEXT_CLIENT_VERSION,1,EGL_NONE},0);
            window=eglCreateWindowSurface(display,configs[0],target,new int[]{EGL_NONE},0);
            if (!eglMakeCurrent(display,window,window,context)) throw new IOException("无法连接视频编码器");
            GLES10.glViewport(0,0,outW,outH);
            GLES10.glEnable(GLES10.GL_TEXTURE_2D);
            GLES10.glBindTexture(GLES10.GL_TEXTURE_2D,1);
            GLES10.glTexParameterf(GLES10.GL_TEXTURE_2D,GLES10.GL_TEXTURE_MIN_FILTER,GLES10.GL_LINEAR);
            GLES10.glTexParameterf(GLES10.GL_TEXTURE_2D,GLES10.GL_TEXTURE_WRAP_S,GLES10.GL_CLAMP_TO_EDGE);
            GLES10.glTexParameterf(GLES10.GL_TEXTURE_2D,GLES10.GL_TEXTURE_WRAP_T,GLES10.GL_CLAMP_TO_EDGE);
            GLES10.glEnableClientState(GLES10.GL_VERTEX_ARRAY);
            GLES10.glEnableClientState(GLES10.GL_TEXTURE_COORD_ARRAY);
            GLES10.glVertexPointer(2,GLES10.GL_FLOAT,0,vertices);
            GLES10.glTexCoordPointer(2,GLES10.GL_FLOAT,0,tex);
            canvas.scale(outW/(float)srcW,outH/(float)srcH);
        }
        void send(Picture picture,Speech.Movie movie,int i) throws IOException {
            picture.draw(canvas,movie,i*SAMPLES);
            if (i==0) GLUtils.texImage2D(GLES10.GL_TEXTURE_2D,0,bitmap,0);
            else GLUtils.texSubImage2D(GLES10.GL_TEXTURE_2D,0,0,0,bitmap);
            GLES10.glDrawArrays(GLES10.GL_TRIANGLE_STRIP,0,4);
            if (!EGLExt.eglPresentationTimeANDROID(display,window,i*1000000000L/FPS) || !eglSwapBuffers(display,window))
                throw new IOException("写入画面失败");
        }
        public void close() {
            eglMakeCurrent(display,EGL_NO_SURFACE,EGL_NO_SURFACE,EGL_NO_CONTEXT);
            eglDestroySurface(display,window);
            eglDestroyContext(display,context);
            eglReleaseThread();
            eglTerminate(display);
            bitmap.recycle();
        }
    }
}
