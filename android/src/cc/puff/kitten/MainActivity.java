package cc.puff.kitten;

import android.app.*;
import android.os.*;
import android.content.*;
import android.content.res.*;
import android.provider.MediaStore;
import android.net.Uri;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.media.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;
import java.io.*;

public final class MainActivity extends Activity {
    static final int GREEN=0xff28674e, DARK=0xff222b26, MUTED=0xff727974, PALE=0xffe4eee6;
    static final int REQ_IMAGE=1001;
    final ArrayList<Speech.Bubble> bubbles=new ArrayList<>();
    final ExecutorService work=Executors.newSingleThreadExecutor();
    int index=0, voiceStyle=Speech.STYLE_CUTE;
    float bgScale=1f, bgOffsetX=0f, bgOffsetY=0f;
    boolean bgEditMode=false;
    volatile Speech speech;
    Picture picture;
    Stage stage;
    EditText input;
    LinearLayout tabs, actions, root;
    TextView count, play, save, remove, hint, voiceBtn, flipBtn, bgModeBtn;
    AudioTrack player;
    Speech.Movie playing;
    boolean busy, binding;
    int dp(int v) { return Math.round(v*getResources().getDisplayMetrics().density); }
    LinearLayout row() {
        LinearLayout layout=new LinearLayout(this);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }
    GradientDrawable pill(int color, int radius) {
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(color); bg.setCornerRadius(dp(radius)); return bg;
    }
    TextView text(String label,int size,int color,boolean bold) {
        TextView v=new TextView(this);
        v.setText(label); v.setTextSize(size); v.setTextColor(color);
        v.setGravity(Gravity.CENTER_VERTICAL);
        if (bold) v.setTypeface(Typeface.DEFAULT_BOLD);
        return v;
    }
    TextView button(String title,int bg,int fg,Runnable click) {
        TextView v=text(title,14,fg,true);
        v.setGravity(Gravity.CENTER); v.setPadding(dp(12),0,dp(12),0);
        v.setBackground(pill(bg,12)); v.setOnClickListener(w->{if(!busy)click.run();});
        v.setFocusable(true); v.setMinHeight(dp(40)); return v;
    }
    LinearLayout.LayoutParams grow(int height) { return new LinearLayout.LayoutParams(0,dp(height),1); }
    void gap(LinearLayout layout,int size) { layout.addView(new Space(this),dp(size),dp(size)); }
    void toast(String s) { Toast.makeText(this,s,Toast.LENGTH_LONG).show(); }

    File customBgFile() { return new File(getFilesDir(),"custom_bg.jpg"); }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            picture=new Picture(getAssets(),customBgFile());
            picture.setBackgroundTransform(bgScale,bgOffsetX,bgOffsetY);
        }
        catch (IOException e) { throw new IllegalStateException(e); }
        restore();
        root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(18),0,dp(18),dp(14));
        root.setOnApplyWindowInsetsListener((v,insets)->{
            int top=insets.getSystemWindowInsetTop(), bottom=insets.getSystemWindowInsetBottom();
            v.setPadding(dp(18),top,dp(18),dp(14)+bottom);
            return insets;
        });
        LinearLayout header=row();
        header.addView(text("猫猫说",23,DARK,true),grow(52));
        header.addView(button("换背景",PALE,GREEN,this::chooseBackground),-2,dp(37));
        gap(header,8);
        header.addView(button("＋ 添加气泡",PALE,GREEN,this::add),-2,dp(37));
        root.addView(header,-1,dp(62));
        stage=new Stage();
        root.addView(stage,new LinearLayout.LayoutParams(-1,0,1));
        hint=text("拖动气泡移动 · 双指缩放大小",12,MUTED,false);
        hint.setGravity(Gravity.CENTER);
        root.addView(hint,-1,dp(31));

        LinearLayout bar=row();
        HorizontalScrollView scroll=new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        tabs=row(); scroll.addView(tabs);
        bar.addView(scroll,grow(42));
        bgModeBtn=button("移背景",Color.TRANSPARENT,GREEN,this::toggleBgEdit);
        bgModeBtn.setTextSize(12); bgModeBtn.setPadding(dp(8),0,dp(8),0);
        bar.addView(bgModeBtn,-2,dp(36));
        flipBtn=button("翻转",Color.TRANSPARENT,GREEN,this::flipBubble);
        flipBtn.setTextSize(12); flipBtn.setPadding(dp(8),0,dp(8),0);
        bar.addView(flipBtn,-2,dp(36));
        remove=button("删除",0,0xffa3554a,this::remove);
        remove.setTextSize(12); remove.setPadding(dp(8),0,dp(8),0);
        bar.addView(remove,-2,dp(36));
        root.addView(bar,-1,dp(46));

        input=new EditText(this) {
            @Override protected void onSelectionChanged(int start,int end) {
                super.onSelectionChanged(start,end);
                if(stage!=null)stage.invalidate();
            }
        };
        input.setTextSize(16); input.setTextColor(DARK);
        input.setHintTextColor(MUTED); input.setHint("输入台词，换行分段…");
        input.setSingleLine(false); input.setGravity(Gravity.TOP|Gravity.START);
        input.setSelectAllOnFocus(true);
        input.setBackground(pill(Color.WHITE,16)); input.setPadding(dp(14),dp(10),dp(14),dp(10));
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(240)});
        input.setVerticalScrollBarEnabled(true);
        input.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int a,int b,int c) {}
            public void onTextChanged(CharSequence s,int a,int b,int c) {}
            public void afterTextChanged(Editable s) {
                if (binding) return;
                stop();
                if (bubbles.isEmpty()) {
                    bubbles.add(new Speech.Bubble("",180,97));
                    index=0; refreshTabs();
                }
                bubbles.get(index).text=s.toString();
                update();
            }
        });
        input.setOnClickListener(v->{stop();stage.invalidate();});
        root.addView(input,-1,dp(121));
        LinearLayout help=row();
        help.addView(text("换行分段，按顺序播放",12,MUTED,false),grow(34));
        voiceBtn=button(Speech.STYLE_NAMES[voiceStyle]+" ▾",PALE,GREEN,this::chooseVoice);
        voiceBtn.setTextSize(12);
        voiceBtn.setPadding(dp(10),0,dp(10),0);
        voiceBtn.setMinHeight(dp(28));
        help.addView(voiceBtn,-2,dp(28));
        gap(help,10);
        count=text("",12,MUTED,false); help.addView(count);
        root.addView(help,-1,dp(35));
        actions=row();
        play=button("播放预览",PALE,GREEN,this::preview);
        save=button("导出视频",GREEN,Color.WHITE,this::export);
        actions.addView(play,grow(50)); gap(actions,10);
        actions.addView(save,new LinearLayout.LayoutParams(0,dp(50),1.45f));
        root.addView(actions,-1,dp(52));
        setContentView(root);
        bind();
        enable(false);
        work.execute(()->{
            try {
                speech=new Speech(getAssets().open("reading.txt"),getAssets().open("voice.bin"));
                runOnUiThread(()->enable(true));
            } catch (Exception e) { runOnUiThread(()->toast("声库读取失败："+e.getMessage())); }
        });
    }

    void refreshTabs() {
        tabs.removeAllViews();
        for (int i=0;i<bubbles.size();i++) {
            int id=i;
            TextView tab=button("气泡 "+(i+1),i==index?DARK:Color.TRANSPARENT,
                i==index?Color.WHITE:MUTED,()->{stop();index=id;bind();});
            tabs.addView(tab,-2,dp(34));
        }
        if (bubbles.isEmpty()) tabs.addView(text("台词",15,DARK,true));
        remove.setVisibility(bubbles.isEmpty()?View.GONE:View.VISIBLE);
        flipBtn.setVisibility(bubbles.isEmpty()?View.GONE:View.VISIBLE);
        tabs.post(()->{
            View v=tabs.getChildAt(index);
            if(v!=null) v.requestRectangleOnScreen(new Rect(0,0,v.getWidth(),v.getHeight()));
        });
    }
    void bind() {
        binding=true;
        input.setText(bubbles.isEmpty()?"":bubbles.get(index).text);
        binding=false;
        refreshTabs(); update();
    }
    void update() {
        count.setText(input.length()+" / 240");
        stage.invalidate();
        remember();
    }
    void chooseBackground() {
        stop(); hideKeyboard();
        if (customBgFile().isFile()) {
            new AlertDialog.Builder(this).setTitle("背景图片")
                .setItems(new String[]{"从相册选择图片","恢复默认小猫"},(d,which)->{
                    if (which==0) openImagePicker();
                    else resetBackground();
                }).show();
        } else {
            openImagePicker();
        }
    }
    void openImagePicker() {
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        try { startActivityForResult(intent,REQ_IMAGE); }
        catch(ActivityNotFoundException e) { toast("无法打开系统相册"); }
    }
    void resetBackground() {
        customBgFile().delete();
        bgScale=1f; bgOffsetX=0f; bgOffsetY=0f;
        remember();
        try {
            picture=new Picture(getAssets(),null);
            picture.setBackgroundTransform(bgScale,bgOffsetX,bgOffsetY);
            stage.invalidate();
            toast("已恢复默认小猫背景");
        }
        catch (IOException e) { toast("恢复失败："+e.getMessage()); }
    }
    void flipBubble() {
        if (bubbles.isEmpty()) return;
        stop();
        Speech.Bubble b=bubbles.get(index);
        b.flip=!b.flip;
        update();
    }
    void toggleBgEdit() {
        stop(); hideKeyboard();
        bgEditMode=!bgEditMode;
        bgModeBtn.setBackground(pill(bgEditMode?GREEN:Color.TRANSPARENT,10));
        bgModeBtn.setTextColor(bgEditMode?Color.WHITE:GREEN);
        resetHint();
    }
    @Override protected void onActivityResult(int req,int res,Intent data) {
        super.onActivityResult(req,res,data);
        if (req!=REQ_IMAGE || res!=RESULT_OK || data==null || data.getData()==null) return;
        final Uri uri=data.getData();
        busy=true;
        hint.setText("正在处理图片…");
        work.execute(()->{
            try {
                saveCustomBackground(uri);
                final Picture next=new Picture(getAssets(),customBgFile());
                runOnUiThread(()->{
                    bgScale=1f; bgOffsetX=0f; bgOffsetY=0f;
                    next.setBackgroundTransform(bgScale,bgOffsetX,bgOffsetY);
                    picture=next;
                    busy=false;
                    remember();
                    resetHint();
                    stage.invalidate();
                    toast("背景已更换，可点「移背景」缩放取景");
                });
            } catch (Exception e) {
                android.util.Log.e("Kitten","Image load error",e);
                runOnUiThread(()->{
                    busy=false;
                    resetHint();
                    toast("图片读取失败："+e.getMessage());
                });
            }
        });
    }
    void saveCustomBackground(Uri uri) throws IOException {
        BitmapFactory.Options bounds=new BitmapFactory.Options();
        bounds.inJustDecodeBounds=true;
        try (InputStream in=getContentResolver().openInputStream(uri)) {
            if (in==null) throw new IOException("无法读取图片");
            BitmapFactory.decodeStream(in,null,bounds);
        }
        if (bounds.outWidth<=0 || bounds.outHeight<=0) throw new IOException("不支持的图片格式");
        int sample=1;
        int minSide=Math.min(bounds.outWidth,bounds.outHeight);
        while (minSide/(sample*2)>=Exporter.SIDE) sample*=2;
        BitmapFactory.Options opts=new BitmapFactory.Options();
        opts.inSampleSize=sample;
        Bitmap raw;
        try (InputStream in=getContentResolver().openInputStream(uri)) {
            if (in==null) throw new IOException("无法读取图片");
            raw=BitmapFactory.decodeStream(in,null,opts);
        }
        if (raw==null) throw new IOException("无法解码图片");
        int deg=0;
        try (InputStream in=getContentResolver().openInputStream(uri)) {
            if (in!=null) {
                int orientation=new ExifInterface(in).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,ExifInterface.ORIENTATION_NORMAL);
                if (orientation==ExifInterface.ORIENTATION_ROTATE_90) deg=90;
                else if (orientation==ExifInterface.ORIENTATION_ROTATE_180) deg=180;
                else if (orientation==ExifInterface.ORIENTATION_ROTATE_270) deg=270;
            }
        } catch (Exception ignored) {}
        Bitmap rotated=raw;
        if (deg!=0) {
            Matrix m=new Matrix();
            m.postRotate(deg);
            rotated=Bitmap.createBitmap(raw,0,0,raw.getWidth(),raw.getHeight(),m,true);
            if (rotated!=raw) raw.recycle();
        }
        int bw=rotated.getWidth(), bh=rotated.getHeight();
        int crop=Math.min(bw,bh);
        int left=(bw-crop)/2, top=(bh-crop)/2;
        Bitmap square=Bitmap.createBitmap(rotated,left,top,crop,crop);
        if (square!=rotated) rotated.recycle();
        Bitmap scaled=square;
        if (crop!=Exporter.SIDE) {
            scaled=Bitmap.createScaledBitmap(square,Exporter.SIDE,Exporter.SIDE,true);
            if (scaled!=square) square.recycle();
        }
        File out=customBgFile();
        File tmp=new File(getFilesDir(),"custom_bg.tmp");
        try (FileOutputStream fos=new FileOutputStream(tmp)) {
            if (!scaled.compress(Bitmap.CompressFormat.JPEG,92,fos)) throw new IOException("保存图片失败");
        } finally {
            scaled.recycle();
        }
        if (out.exists()) out.delete();
        if (!tmp.renameTo(out)) throw new IOException("写入背景失败");
    }
    void add() {
        if (bubbles.size()>=12) {toast("最多可添加 12 个气泡");return;}
        stop();
        index=bubbles.size();
        bubbles.add(new Speech.Bubble("",165+(index%2)*22,97+(index%3)*54));
        bind();
        input.requestFocus();
        getSystemService(InputMethodManager.class).showSoftInput(input,InputMethodManager.SHOW_IMPLICIT);
    }
    void remove() {
        stop();
        if (bubbles.isEmpty()) return;
        Speech.Bubble deleted=bubbles.remove(index);
        int old=index;
        index=Math.max(0,Math.min(index,bubbles.size()-1)); bind();
        hint.setText("气泡已删除，点此撤销");
        hint.setTextColor(GREEN);
        hint.setOnClickListener(v->{
            if (busy || bubbles.size()>=12) return;
            stop(); index=Math.min(old,bubbles.size()); bubbles.add(index,deleted); bind(); resetHint();
        });
        hint.removeCallbacks(reset); hint.postDelayed(reset,5000);
    }
    final Runnable reset=this::resetHint;
    void resetHint() {
        hint.setText(bgEditMode?"拖动平移背景 · 双指缩放取景":"拖动气泡移动 · 双指缩放大小");
        hint.setTextColor(MUTED); hint.setOnClickListener(null);
    }
    void enable(boolean enabled) {
        play.setEnabled(enabled); save.setEnabled(enabled);
        play.setAlpha(enabled?1:.6f);
    }
    void hideKeyboard() {
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(input.getWindowToken(),0);
        input.clearFocus();
    }
    void chooseVoice() {
        stop();
        new AlertDialog.Builder(this).setTitle("音色风格")
            .setSingleChoiceItems(Speech.STYLE_NAMES,voiceStyle,(d,which)->{
                voiceStyle=which;
                voiceBtn.setText(Speech.STYLE_NAMES[voiceStyle]+" ▾");
                remember();
                d.dismiss();
            }).show();
    }
    void preview() {
        if(player!=null) {stop();return;}
        hideKeyboard();
        try {
            playing=speech.prepare(bubbles,voiceStyle);
            player=new AudioTrack.Builder().setTransferMode(AudioTrack.MODE_STATIC)
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(Speech.RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setBufferSizeInBytes(playing.pcm.length).build();
            if (player.write(playing.pcm,0,playing.pcm.length)!=playing.pcm.length)
                throw new IllegalStateException("音频暂时无法播放");
            player.play(); play.setText("停止"); stage.invalidate();
        } catch(Exception e) {stop();toast(e.getMessage());}
    }
    void stop() {
        if(player!=null) {
            player.release(); player=null;
        }
        playing=null; play.setText("播放预览"); stage.invalidate();
    }
    void export() {
        stop(); hideKeyboard();
        final Speech.Movie movie;
        try { movie=speech.prepare(bubbles,voiceStyle); }
        catch(Exception e) {toast(e.getMessage());return;}
        busy=true; enable(false); input.setEnabled(false); save.setText("导出中 0%");
        work.execute(()->{
            try {
                Uri uri=publish(movie);
                runOnUiThread(()->{
                    if (isDestroyed()) return;
                    new AlertDialog.Builder(this).setTitle("已保存到相册")
                        .setMessage("视频在 Movies / 猫猫说 文件夹中。")
                        .setNegativeButton("完成",null).setPositiveButton("播放视频",(d,k)->{
                            try {startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"video/mp4")
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));}
                            catch(ActivityNotFoundException e) {toast("请在相册中打开");}
                        }).show();
                });
            } catch(Exception e) {
                android.util.Log.e("Kitten","Export error",e);
                runOnUiThread(()->toast("导出失败："+e.getMessage()));
            } finally {
                runOnUiThread(()->{busy=false;enable(true);input.setEnabled(true);save.setText("导出视频");});
            }
        });
    }
    Uri publish(Speech.Movie movie) throws IOException {
        File file=File.createTempFile("clip",".mp4",getCacheDir());
        try {
            // Separate Paint/Canvas state for the worker.
            Picture exportPic=new Picture(getAssets(),customBgFile());
            exportPic.setBackgroundTransform(bgScale,bgOffsetX,bgOffsetY);
            new Exporter(file).write(exportPic,movie,
                percent->runOnUiThread(()->save.setText("导出中 "+percent+"%")));
            ContentResolver cr=getContentResolver();
            ContentValues values=new ContentValues();
            values.put(MediaStore.Video.Media.DISPLAY_NAME,"猫猫说_"+System.currentTimeMillis()+".mp4");
            values.put(MediaStore.Video.Media.RELATIVE_PATH,"Movies/猫猫说");
            values.put(MediaStore.Video.Media.MIME_TYPE,"video/mp4");
            values.put(MediaStore.Video.Media.IS_PENDING,1);
            Uri uri=cr.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,values);
            if (uri==null) throw new IOException("无法创建视频文件");
            try {
                try (InputStream in=new FileInputStream(file);OutputStream out=cr.openOutputStream(uri)) {
                    byte[] buffer=new byte[65536]; int n;
                    while ((n=in.read(buffer))!=-1) out.write(buffer,0,n);
                }
                values.clear(); values.put(MediaStore.Video.Media.IS_PENDING,0);
                if (cr.update(uri,values,null,null)!=1) throw new IOException("视频未保存");
                return uri;
            } catch (Exception e) { cr.delete(uri,null,null); throw e; }
        } finally { file.delete(); }
    }
    void remember() {
        JSONArray data=new JSONArray();
        try {
            for (Speech.Bubble b:bubbles) {
                data.put(new JSONArray().put(b.text).put((int)b.x).put((int)b.y)
                    .put(Math.round(b.scale*100)/100.0).put(b.flip));
            }
        } catch (JSONException ignored) {}
        getPreferences(0).edit()
            .putString("draft",data.toString())
            .putInt("voice_style",voiceStyle)
            .putFloat("bg_scale",bgScale)
            .putFloat("bg_ox",bgOffsetX)
            .putFloat("bg_oy",bgOffsetY)
            .apply();
    }
    void restore() {
        voiceStyle=Math.max(0,Math.min(Speech.STYLE_NAMES.length-1,getPreferences(0).getInt("voice_style",Speech.STYLE_CUTE)));
        bgScale=Math.max(1f,Math.min(3f,getPreferences(0).getFloat("bg_scale",1f)));
        bgOffsetX=getPreferences(0).getFloat("bg_ox",0f);
        bgOffsetY=getPreferences(0).getFloat("bg_oy",0f);
        try {
            JSONArray data=new JSONArray(getPreferences(0).getString("draft",""));
            for (int i=0;i<data.length();i++) {
                JSONArray a=data.getJSONArray(i);
                float sc=(float)a.optDouble(3,1.0);
                boolean fl=a.optBoolean(4,false);
                bubbles.add(new Speech.Bubble(a.getString(0),a.getInt(1),a.getInt(2),
                    Math.max(0.65f,Math.min(1.5f,sc)),fl));
            }
        } catch(JSONException e) { bubbles.clear(); bubbles.add(new Speech.Bubble(Speech.EXAMPLE,180,97)); }
    }
    @Override protected void onPause() {stop();super.onPause();}
    @Override protected void onDestroy() {work.shutdownNow();super.onDestroy();}

    final class Stage extends View {
        float offsetX,offsetY,lastX,lastY;
        boolean dragging,scaling;
        final ScaleGestureDetector pincher;
        Stage() {
            super(MainActivity.this);
            setContentDescription("小猫预览，可拖动气泡或调整背景");
            pincher=new ScaleGestureDetector(MainActivity.this,new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override public boolean onScaleBegin(ScaleGestureDetector d) {
                    if (busy || player!=null) return false;
                    scaling=true; dragging=false;
                    return true;
                }
                @Override public boolean onScale(ScaleGestureDetector d) {
                    float factor=d.getScaleFactor();
                    if (bgEditMode) {
                        picture.setBackgroundTransform(bgScale*factor,bgOffsetX,bgOffsetY);
                        bgScale=picture.bgScale; bgOffsetX=picture.bgOffsetX; bgOffsetY=picture.bgOffsetY;
                        invalidate();
                        return true;
                    }
                    if (!bubbles.isEmpty()) {
                        Speech.Bubble b=bubbles.get(index);
                        b.scale=Math.max(0.65f,Math.min(1.5f,b.scale*factor));
                        invalidate();
                        return true;
                    }
                    return false;
                }
                @Override public void onScaleEnd(ScaleGestureDetector d) {
                    scaling=false;
                    remember();
                }
            });
        }
        @Override protected void onMeasure(int w,int h) {
            int side=Math.min(MeasureSpec.getSize(w),MeasureSpec.getSize(h));
            setMeasuredDimension(side,side);
        }
        @Override protected void onDraw(Canvas c) {
            c.save();
            c.scale(getWidth()/576f,getHeight()/576f);
            Path clip=new Path();
            clip.addRoundRect(0,0,576,576,29,29,Path.Direction.CW); c.clipPath(clip);
            if (player!=null) {
                int sample=player.getPlaybackHeadPosition();
                picture.draw(c,playing,sample);
                if (sample>=playing.samples()) stop();
                else postInvalidateOnAnimation();
            } else {
                picture.background(c);
                if (!bubbles.isEmpty()) {
                    Speech.Bubble b=bubbles.get(index);
                    List<String> parts=Speech.split(b.text);
                    int cursor=Math.max(0,input.getSelectionStart());
                    String active=parts.isEmpty()?"":parts.get(0);
                    int pos=0;
                    for (String s:parts) {
                        int at=b.text.indexOf(s,pos);
                        if(at>cursor)break;
                        active=s; pos=at+s.length();
                    }
                    picture.bubble(c,b,active,0);
                }
            }
            c.restore();
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            if(busy)return false;
            pincher.onTouchEvent(e);
            if (scaling) return true;
            float x=e.getX()*576/getWidth(),y=e.getY()*576/getHeight();
            if (bgEditMode) {
                switch(e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        if(player!=null) {stop();return true;}
                        lastX=x; lastY=y; dragging=true;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (dragging && e.getPointerCount()==1) {
                            picture.setBackgroundTransform(bgScale,bgOffsetX+(x-lastX),bgOffsetY+(y-lastY));
                            bgOffsetX=picture.bgOffsetX; bgOffsetY=picture.bgOffsetY;
                            lastX=x; lastY=y;
                            invalidate();
                        }
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        dragging=false; remember(); break;
                }
                return true;
            }
            if(bubbles.isEmpty())return false;
            Speech.Bubble b=bubbles.get(index);
            switch(e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if(player!=null) {stop();return true;}
                    offsetX=x-b.x;offsetY=y-b.y;
                    float hitX=102*b.scale, hitY=96*b.scale;
                    dragging=Math.abs(offsetX)<hitX && Math.abs(offsetY)<hitY;
                    if(!dragging)hideKeyboard();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (dragging && e.getPointerCount()==1) {
                        b.x=Math.max(80,Math.min(496,x-offsetX));
                        b.y=Math.max(60,Math.min(480,y-offsetY));
                        invalidate();
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    dragging=false;remember();break;
            }
            return true;
        }
    }
}
