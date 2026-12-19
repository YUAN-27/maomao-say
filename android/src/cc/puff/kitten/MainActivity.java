package cc.puff.kitten;

import android.app.*;
import android.os.*;
import android.content.*;
import android.content.res.*;
import android.provider.MediaStore;
import android.net.Uri;
import android.graphics.*;
import android.graphics.drawable.*;
import android.media.*;
import android.text.*;
import android.view.*;
import android.view.animation.OvershootInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;
import java.io.*;

public final class MainActivity extends Activity {
    // Design tokens inspired by KernelSU-Style-UI-Kit (Miuix / Material 3 tonal cards).
    static final int THEME_SYSTEM=0, THEME_LIGHT=1, THEME_DARK=2;
    static final String[] THEME_NAMES={"跟随系统","浅色","深色"};
    static final String[] THEME_LABELS={"自动","浅色","深色"};
    int themeMode=THEME_SYSTEM;
    boolean darkMode;
    int BG, CARD, CARD_BORDER, DIVIDER, TEXT, MUTED, ACCENT, ACCENT_SOFT, TONAL, DANGER, DANGER_SOFT, RIPPLE;
    void initPalette() {
        themeMode=Math.max(0,Math.min(2,getPreferences(0).getInt("theme_mode",THEME_SYSTEM)));
        boolean sysDark=(getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        darkMode=themeMode==THEME_DARK || (themeMode==THEME_SYSTEM && sysDark);
        if (darkMode) {
            BG=0xff0f1114; CARD=0xff191c22; CARD_BORDER=0xff262a33; DIVIDER=0xff262a33;
            TEXT=0xfff0f2f5; MUTED=0xff949ca8;
            ACCENT=0xff55b58a; ACCENT_SOFT=0xff1d332a;
            TONAL=0xff252a33; DANGER=0xffe57373; DANGER_SOFT=0xff352222; RIPPLE=0x28ffffff;
        } else {
            BG=0xfff4f5f7; CARD=0xffffffff; CARD_BORDER=0xffe6e9ef; DIVIDER=0xffedf0f4;
            TEXT=0xff16191f; MUTED=0xff6d7582;
            ACCENT=0xff2e6f54; ACCENT_SOFT=0xffe4f0ea;
            TONAL=0xffeceff4; DANGER=0xffb54742; DANGER_SOFT=0xfffaeaea; RIPPLE=0x1c000000;
        }
        Window w=getWindow();
        w.setBackgroundDrawable(new ColorDrawable(BG));
        w.setStatusBarColor(BG);
        w.setNavigationBarColor(BG);
    }
    void applySystemBars() {
        try {
            Window w=getWindow();
            if (w.peekDecorView()==null) return;
            if (Build.VERSION.SDK_INT>=30) {
                WindowInsetsController ctrl=w.getInsetsController();
                if (ctrl!=null) {
                    int mask=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                    ctrl.setSystemBarsAppearance(darkMode?0:mask,mask);
                }
            } else {
                int flags=w.getDecorView().getSystemUiVisibility();
                int lightFlags=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                w.getDecorView().setSystemUiVisibility(darkMode ? (flags & ~lightFlags) : (flags | lightFlags));
            }
        } catch (Throwable ignored) {}
    }
    AlertDialog.Builder dialogBuilder() {
        return new AlertDialog.Builder(this,
            darkMode?android.R.style.Theme_Material_Dialog_Alert:android.R.style.Theme_Material_Light_Dialog_Alert);
    }
    static final int REQ_IMAGE=1001, REQ_CHAR=1002;
    final ArrayList<Speech.Bubble> bubbles=new ArrayList<>();
    final ExecutorService work=Executors.newSingleThreadExecutor();
    int index=0, voiceStyle=Speech.STYLE_CUTE;
    float bgScale=1f, bgOffsetX=0f, bgOffsetY=0f;
    float charX=Picture.SIDE/2f, charY=390f, charScale=1f;
    boolean charFlip=false;
    String charPreset="";
    volatile Speech speech;
    Picture picture;
    Stage stage;
    EditText input;
    LinearLayout tabs, actions, root;
    TextView count, play, save, hint, voiceBtn;
    ImageButton flipIconBtn, removeIconBtn;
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
    GradientDrawable outlinedPill(int fill, int stroke, float strokeDp, int radius) {
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(fill); bg.setCornerRadius(dp(radius));
        if (stroke!=0 && strokeDp>0) bg.setStroke(Math.max(1,Math.round(strokeDp*getResources().getDisplayMetrics().density)),stroke);
        return bg;
    }
    LayerDrawable cardWithEdge(int fill, int stroke, int edge, int radius, float edgeDp) {
        int e=Math.max(1,Math.round(edgeDp*getResources().getDisplayMetrics().density));
        GradientDrawable base=pill(edge,radius);
        GradientDrawable top=outlinedPill(fill,stroke,1.5f,radius);
        LayerDrawable ld=new LayerDrawable(new Drawable[]{base,top});
        ld.setLayerInset(0,0,e,0,0);
        ld.setLayerInset(1,0,0,0,e);
        return ld;
    }
    Drawable iconRipple(int pressedColor, int radius) {
        StateListDrawable st=new StateListDrawable();
        st.addState(new int[]{android.R.attr.state_pressed},pill(pressedColor,radius));
        st.addState(new int[]{},new ColorDrawable(Color.TRANSPARENT));
        return st;
    }
    Drawable primaryButtonBg() {
        return rippleBg(ACCENT,26);
    }
    void bounceOnPress(View v) {
        v.setOnTouchListener((view,ev)->{
            if (!view.isEnabled()) return false;
            int act=ev.getActionMasked();
            if (act==MotionEvent.ACTION_DOWN) {
                view.animate().scaleX(0.96f).scaleY(0.96f).setDuration(70).start();
            } else if (act==MotionEvent.ACTION_UP || act==MotionEvent.ACTION_CANCEL) {
                view.animate().scaleX(1f).scaleY(1f).setDuration(130)
                    .setInterpolator(new OvershootInterpolator(1.4f)).start();
            }
            return false;
        });
    }
    void expandHitArea(View child, int minDp) {
        View parent=(View)child.getParent();
        if (parent==null) return;
        parent.post(()->{
            int min=dp(minDp);
            Rect r=new Rect();
            child.getHitRect(r);
            int dw=Math.max(0,(min-r.width())/2);
            int dh=Math.max(0,(min-r.height())/2);
            if (dw>0 || dh>0) {
                r.inset(-dw,-dh);
                parent.setTouchDelegate(new TouchDelegate(r,child));
            }
        });
    }
    void setStartIcon(TextView v, int resId, int padDp) {
        if (resId==0) v.setCompoundDrawablesRelativeWithIntrinsicBounds(0,0,0,0);
        else v.setCompoundDrawablesRelativeWithIntrinsicBounds(resId,0,0,0);
        v.setCompoundDrawablePadding(dp(padDp));
    }
    GradientDrawable cardBg(int fill, int stroke, int radius) {
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(fill); bg.setCornerRadius(dp(radius));
        if (stroke!=0) bg.setStroke(Math.max(1,Math.round(getResources().getDisplayMetrics().density)),stroke);
        return bg;
    }
    Drawable rippleBg(int color, int radius) {
        return new RippleDrawable(ColorStateList.valueOf(RIPPLE),pill(color,radius),pill(Color.WHITE,radius));
    }
    View hairline() {
        View v=new View(this);
        v.setBackgroundColor(DIVIDER);
        return v;
    }
    void setStartIcon(TextView v, int resId, int padDp, int tintColor) {
        if (resId==0) {
            v.setCompoundDrawablesRelativeWithIntrinsicBounds(null,null,null,null);
            return;
        }
        Drawable d=getDrawable(resId);
        if (d!=null) {
            d=d.mutate();
            d.setTint(tintColor);
        }
        v.setCompoundDrawablesRelativeWithIntrinsicBounds(d,null,null,null);
        v.setCompoundDrawablePadding(dp(padDp));
    }
    ImageButton makeIconBtn(int resId, String label, int tintColor, int bgColor, Runnable click) {
        ImageButton b=new ImageButton(this);
        Drawable d=getDrawable(resId);
        if (d!=null) {
            d=d.mutate();
            d.setTint(tintColor);
            b.setImageDrawable(d);
        }
        b.setScaleType(ImageView.ScaleType.CENTER);
        b.setBackground(rippleBg(bgColor,16));
        b.setContentDescription(label);
        b.setTooltipText(label);
        b.setOnClickListener(w->{if(!busy)click.run();});
        b.setFocusable(true);
        return b;
    }
    TextView button(String title,int bgColor,int fg,int radius,int padDp,Runnable click) {
        TextView v=text(title,14,fg,true);
        v.setGravity(Gravity.CENTER); v.setPadding(dp(padDp),0,dp(padDp),0);
        v.setBackground(rippleBg(bgColor,radius)); v.setOnClickListener(w->{if(!busy)click.run();});
        v.setFocusable(true); v.setClickable(true); v.setMinHeight(dp(36));
        return v;
    }
    Drawable inputBackground(boolean focused, boolean enabled) {
        return new ColorDrawable(Color.TRANSPARENT);
    }
    TextView text(String label,float size,int color,boolean bold) {
        TextView v=new TextView(this);
        v.setText(label); v.setTextSize(size); v.setTextColor(color);
        v.setGravity(Gravity.CENTER_VERTICAL);
        if (bold) v.setTypeface(Typeface.DEFAULT_BOLD);
        return v;
    }
    TextView button(String title,Drawable bg,int fg,int padDp,Runnable click) {
        TextView v=text(title,14,fg,true);
        v.setGravity(Gravity.CENTER); v.setPadding(dp(padDp),0,dp(padDp),0);
        v.setBackground(bg); v.setOnClickListener(w->{if(!busy)click.run();});
        v.setFocusable(true); v.setMinHeight(dp(38));
        bounceOnPress(v);
        return v;
    }
    ImageButton makeIconBtn(int resId, String label, int pressedBg, Runnable click) {
        ImageButton b=new ImageButton(this);
        b.setImageResource(resId);
        b.setScaleType(ImageView.ScaleType.CENTER);
        b.setBackground(iconRipple(pressedBg,18));
        b.setContentDescription(label);
        b.setTooltipText(label);
        b.setOnClickListener(w->{if(!busy)click.run();});
        b.setFocusable(true);
        bounceOnPress(b);
        return b;
    }
    LinearLayout.LayoutParams grow(int height) { return new LinearLayout.LayoutParams(0,dp(height),1); }
    void gap(LinearLayout layout,int size) { layout.addView(new Space(this),dp(size),dp(size)); }
    void toast(String s) { Toast.makeText(this,s,Toast.LENGTH_LONG).show(); }

    File customBgFile() { return new File(getFilesDir(),"custom_bg.jpg"); }
    File customCharFile() { return new File(getFilesDir(),"custom_char.png"); }
    Picture makePicture() throws IOException {
        Picture p=new Picture(getAssets(),customBgFile(),customCharFile(),charPreset);
        p.setBackgroundTransform(bgScale,bgOffsetX,bgOffsetY);
        p.setCharacterTransform(charX,charY,charScale,charFlip);
        return p;
    }
    String[] listCharPresets() {
        try {
            String[] names=getAssets().list("chars");
            if (names==null) return new String[0];
            ArrayList<String> out=new ArrayList<>();
            for (String n:names) {
                String lower=n.toLowerCase(Locale.ROOT);
                if (lower.endsWith(".png") || lower.endsWith(".webp") || lower.endsWith(".jpg")) out.add(n);
            }
            Collections.sort(out);
            return out.toArray(new String[0]);
        } catch (IOException e) { return new String[0]; }
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        initPalette();
        restore();
        try { picture=makePicture(); }
        catch (IOException e) { throw new IllegalStateException(e); }
        root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(16),0,dp(16),dp(14));
        root.setOnApplyWindowInsetsListener((v,insets)->{
            int top, bottom;
            if (Build.VERSION.SDK_INT>=30) {
                Insets bars=insets.getInsets(WindowInsets.Type.systemBars());
                top=bars.top; bottom=bars.bottom;
            } else {
                top=insets.getSystemWindowInsetTop();
                bottom=insets.getSystemWindowInsetBottom();
            }
            v.setPadding(dp(16),top+dp(4),dp(16),dp(14)+bottom);
            return insets;
        });

        LinearLayout header=row();
        ImageView logo=new ImageView(this);
        Drawable mark=getDrawable(R.drawable.ic_logo_mark);
        if (mark!=null) { mark=mark.mutate(); mark.setTint(ACCENT); logo.setImageDrawable(mark); }
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        header.addView(logo,dp(26),dp(26));
        gap(header,8);
        LinearLayout titleWrap=row();
        titleWrap.addView(text("猫猫说",22,TEXT,true));
        gap(titleWrap,8);
        TextView themeChip=text(THEME_LABELS[themeMode]+" ▾",11f,ACCENT,true);
        themeChip.setBackground(rippleBg(ACCENT_SOFT,10));
        themeChip.setPadding(dp(8),dp(3),dp(8),dp(3));
        themeChip.setClickable(true); themeChip.setFocusable(true);
        themeChip.setContentDescription("切换浅色或深色主题");
        themeChip.setOnClickListener(w->{if(!busy)chooseTheme();});
        titleWrap.addView(themeChip);
        header.addView(titleWrap,grow(48));
        TextView bgBtn=button("素材",TONAL,TEXT,18,11,this::chooseMedia);
        bgBtn.setTextSize(13);
        setStartIcon(bgBtn,R.drawable.ic_image,5,TEXT);
        header.addView(bgBtn,-2,dp(36));
        gap(header,8);
        TextView addBtn=button("＋ 气泡",ACCENT_SOFT,ACCENT,18,12,this::add);
        addBtn.setTextSize(13);
        header.addView(addBtn,-2,dp(36));
        root.addView(header,-1,dp(56));

        stage=new Stage();
        FrameLayout stageCard=new FrameLayout(this);
        stageCard.setBackground(cardBg(CARD,CARD_BORDER,22));
        stageCard.setPadding(dp(4),dp(4),dp(4),dp(4));
        stageCard.addView(stage,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
        root.addView(stageCard,new LinearLayout.LayoutParams(-1,0,1));

        LinearLayout hintWrap=row();
        hintWrap.setGravity(Gravity.CENTER);
        hint=text("拖动气泡 / 小猫 / 背景 · 双指缩放",12,MUTED,false);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(dp(12),0,dp(12),0);
        hintWrap.addView(hint,-2,dp(24));
        root.addView(hintWrap,-1,dp(30));

        // Unified Miuix / KernelSU-style editor card.
        LinearLayout editorCard=new LinearLayout(this);
        editorCard.setOrientation(LinearLayout.VERTICAL);
        editorCard.setBackground(cardBg(CARD,CARD_BORDER,20));

        LinearLayout bar=row();
        bar.setPadding(dp(10),dp(6),dp(8),dp(6));
        HorizontalScrollView scroll=new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        tabs=row(); scroll.addView(tabs);
        bar.addView(scroll,grow(34));
        gap(bar,6);
        ImageButton flipIb=makeIconBtn(R.drawable.ic_flip,"翻转气泡",TEXT,TONAL,this::flipBubble);
        flipIb.setPadding(dp(8),dp(8),dp(8),dp(8));
        bar.addView(flipIb,dp(34),dp(34));
        gap(bar,6);
        ImageButton removeIb=makeIconBtn(R.drawable.ic_trash,"删除气泡",DANGER,DANGER_SOFT,this::remove);
        removeIb.setPadding(dp(8),dp(8),dp(8),dp(8));
        bar.addView(removeIb,dp(34),dp(34));
        editorCard.addView(bar,-1,dp(46));
        editorCard.addView(hairline(),-1,1);

        input=new EditText(this) {
            @Override protected void onSelectionChanged(int start,int end) {
                super.onSelectionChanged(start,end);
                if(stage!=null)stage.invalidate();
            }
        };
        input.setTextSize(15.5f); input.setTextColor(TEXT);
        input.setHintTextColor(MUTED); input.setHint("写点想让小猫说的话，换行分段…");
        input.setSingleLine(false); input.setGravity(Gravity.TOP|Gravity.START);
        input.setSelectAllOnFocus(true);
        input.setLineSpacing(dp(3),1f);
        input.setBackgroundColor(Color.TRANSPARENT);
        input.setPadding(dp(14),dp(11),dp(14),dp(11));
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
        editorCard.addView(input,-1,dp(106));
        editorCard.addView(hairline(),-1,1);

        LinearLayout help=row();
        help.setPadding(dp(14),dp(6),dp(14),dp(6));
        help.addView(text("换行分段，按序播放",12,MUTED,false),grow(28));
        voiceBtn=button(Speech.STYLE_NAMES[voiceStyle]+" ▾",ACCENT_SOFT,ACCENT,14,10,this::chooseVoice);
        voiceBtn.setTextSize(12);
        voiceBtn.setMinHeight(dp(28));
        setStartIcon(voiceBtn,R.drawable.ic_voice,5,ACCENT);
        help.addView(voiceBtn,-2,dp(28));
        gap(help,10);
        count=text("",12,MUTED,false); help.addView(count);
        editorCard.addView(help,-1,dp(40));
        root.addView(editorCard,-1,-2);

        gap(root,12);
        actions=row();
        play=button("播放预览",TONAL,TEXT,26,12,this::preview);
        play.setTextSize(15);
        setStartIcon(play,R.drawable.ic_play,6,TEXT);
        save=button("导出",ACCENT,Color.WHITE,26,14,this::chooseExport);
        save.setTextSize(15);
        setStartIcon(save,R.drawable.ic_export,6,Color.WHITE);
        actions.addView(play,grow(52)); gap(actions,10);
        actions.addView(save,new LinearLayout.LayoutParams(0,dp(52),1.45f));
        root.addView(actions,-1,dp(52));

        setContentView(root);
        root.post(this::applySystemBars);
        flipIconBtn=flipIb;
        removeIconBtn=removeIb;
        expandHitArea(voiceBtn,44);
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
            boolean sel=(i==index);
            TextView tab=button("气泡 "+(i+1),sel?TEXT:Color.TRANSPARENT,sel?CARD:MUTED,16,12,()->{stop();index=id;bind();});
            tab.setTextSize(12.5f);
            tab.setMinHeight(dp(32));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,dp(32));
            lp.setMarginEnd(dp(4));
            tabs.addView(tab,lp);
        }
        if (bubbles.isEmpty()) tabs.addView(text("台词",14,TEXT,true));
        if (removeIconBtn!=null) removeIconBtn.setVisibility(bubbles.isEmpty()?View.GONE:View.VISIBLE);
        if (flipIconBtn!=null) flipIconBtn.setVisibility(bubbles.isEmpty()?View.GONE:View.VISIBLE);
        tabs.post(()->{
            if (index>=0 && index<tabs.getChildCount()) {
                View v=tabs.getChildAt(index);
                if(v!=null) v.requestRectangleOnScreen(new Rect(0,0,v.getWidth(),v.getHeight()));
            }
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
    void chooseTheme() {
        stop();
        dialogBuilder().setTitle("外观主题")
            .setSingleChoiceItems(THEME_NAMES,themeMode,(d,which)->{
                d.dismiss();
                if (which==themeMode) return;
                themeMode=which;
                getPreferences(0).edit().putInt("theme_mode",themeMode).apply();
                recreate();
            }).show();
    }
    void chooseMedia() {
        stop(); hideKeyboard();
        ArrayList<String> items=new ArrayList<>();
        ArrayList<Runnable> actions=new ArrayList<>();
        items.add("上传小猫人物（支持抠图）");
        actions.add(()->openPicker(REQ_CHAR));
        String[] presets=listCharPresets();
        if (presets.length>0) {
            items.add("选择预设小猫");
            actions.add(()->chooseCharPreset(presets));
        }
        if (picture.character!=null) {
            items.add("翻转小猫人物");
            actions.add(()->{
                charFlip=!charFlip;
                picture.setCharacterTransform(charX,charY,charScale,charFlip);
                remember(); stage.invalidate();
            });
            items.add("清除小猫人物");
            actions.add(this::clearCharacter);
        }
        items.add("上传背景图片");
        actions.add(()->openPicker(REQ_IMAGE));
        if (customBgFile().isFile()) {
            items.add("恢复默认背景");
            actions.add(this::resetBackground);
        }
        dialogBuilder().setTitle("图层素材")
            .setItems(items.toArray(new String[0]),(d,which)->actions.get(which).run())
            .show();
    }
    void chooseCharPreset(String[] presets) {
        String[] labels=new String[presets.length];
        for (int i=0;i<presets.length;i++) {
            String s=presets[i];
            int dot=s.lastIndexOf('.');
            labels[i]=dot>0 ? s.substring(0,dot) : s;
        }
        dialogBuilder().setTitle("选择预设小猫")
            .setItems(labels,(d,which)->{
                charPreset=presets[which];
                charX=Picture.SIDE/2f; charY=390f; charScale=1f; charFlip=false;
                customCharFile().delete();
                remember();
                try { picture=makePicture(); stage.invalidate(); toast("已切换小猫人物"); }
                catch (IOException e) { toast("加载失败："+e.getMessage()); }
            }).show();
    }
    void openPicker(int req) {
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        try { startActivityForResult(intent,req); }
        catch(ActivityNotFoundException e) { toast("无法打开系统相册"); }
    }
    void clearCharacter() {
        charPreset="";
        customCharFile().delete();
        try { picture=makePicture(); remember(); stage.invalidate(); toast("已清除小猫人物"); }
        catch (IOException e) { toast("清除失败："+e.getMessage()); }
    }
    void resetBackground() {
        customBgFile().delete();
        bgScale=1f; bgOffsetX=0f; bgOffsetY=0f;
        remember();
        try {
            picture=makePicture();
            stage.invalidate();
            toast("已恢复默认背景");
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
    Bitmap decodeOriented(Uri uri, int maxSide) throws IOException {
        BitmapFactory.Options bounds=new BitmapFactory.Options();
        bounds.inJustDecodeBounds=true;
        try (InputStream in=getContentResolver().openInputStream(uri)) {
            if (in==null) throw new IOException("无法读取图片");
            BitmapFactory.decodeStream(in,null,bounds);
        }
        if (bounds.outWidth<=0 || bounds.outHeight<=0) throw new IOException("不支持的图片格式");
        int sample=1;
        int longest=Math.max(bounds.outWidth,bounds.outHeight);
        while (longest/(sample*2)>=maxSide) sample*=2;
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
            Matrix m=new Matrix(); m.postRotate(deg);
            rotated=Bitmap.createBitmap(raw,0,0,raw.getWidth(),raw.getHeight(),m,true);
            if (rotated!=raw) raw.recycle();
        }
        return Cutout.fitMaxSide(rotated,maxSide);
    }
    void showCutoutDialog(final Bitmap src) {
        final boolean hasAlpha=Cutout.hasTransparency(src);
        final int[] mode={hasAlpha ? Cutout.MODE_ORIGINAL : Cutout.MODE_STANDARD};
        final int[] gen={0};
        final Bitmap[] current={Cutout.process(src,mode[0])};
        final Bitmap checker=Cutout.checkerboard(Math.max(64,dp(220)),Math.max(6,dp(12)));

        LinearLayout box=new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(18),dp(14),dp(18),dp(8));

        FrameLayout previewWrap=new FrameLayout(this);
        previewWrap.setBackground(cardBg(CARD,CARD_BORDER,16));
        ImageView checkerView=new ImageView(this);
        checkerView.setImageBitmap(checker);
        checkerView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        checkerView.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0,0,v.getWidth(),v.getHeight(),dp(14));
            }
        });
        checkerView.setClipToOutline(true);
        previewWrap.addView(checkerView,new FrameLayout.LayoutParams(dp(220),dp(220)));

        ImageView img=new ImageView(this);
        img.setImageBitmap(current[0]);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        img.setPadding(dp(10),dp(10),dp(10),dp(10));
        previewWrap.addView(img,new FrameLayout.LayoutParams(dp(220),dp(220)));
        box.addView(previewWrap);

        TextView note=text(hasAlpha?"已检测到透明通道，保留原图":"可切换抠图强度（纯色/浅色背景效果最好）",12,MUTED,false);
        note.setGravity(Gravity.CENTER);
        note.setPadding(0,dp(10),0,dp(8));
        box.addView(note);

        LinearLayout modesRow=row();
        modesRow.setGravity(Gravity.CENTER);
        final TextView[] pills=new TextView[Cutout.MODE_NAMES.length];
        Runnable paintPills=()->{
            for (int i=0;i<pills.length;i++) {
                boolean sel=i==mode[0];
                pills[i].setBackground(rippleBg(sel?ACCENT:TONAL,14));
                pills[i].setTextColor(sel?Color.WHITE:TEXT);
            }
        };
        for (int i=0;i<Cutout.MODE_NAMES.length;i++) {
            final int m=i;
            TextView p=text(Cutout.MODE_NAMES[i],13,TEXT,true);
            p.setGravity(Gravity.CENTER);
            p.setPadding(dp(12),dp(6),dp(12),dp(6));
            p.setClickable(true); p.setFocusable(true);
            p.setOnClickListener(v->{
                if (mode[0]==m) return;
                mode[0]=m;
                final int myGen=++gen[0];
                paintPills.run();
                work.execute(()->{
                    final Bitmap next;
                    try { next=Cutout.process(src,m); }
                    catch (Throwable err) { return; }
                    runOnUiThread(()->{
                        if (myGen!=gen[0] || isDestroyed() || isFinishing()) return;
                        current[0]=next;
                        img.setImageBitmap(next);
                    });
                });
            });
            pills[i]=p;
            modesRow.addView(p);
            if (i+1<Cutout.MODE_NAMES.length) gap(modesRow,6);
        }
        paintPills.run();
        if (!hasAlpha) box.addView(modesRow);

        AlertDialog dialog=dialogBuilder().setTitle("小猫人物抠图")
            .setView(box)
            .setNegativeButton("取消",(d,k)->{
                gen[0]++;
                img.setImageDrawable(null);
                checkerView.setImageDrawable(null);
            })
            .setPositiveButton("使用人物",(d,k)->{
                gen[0]++;
                final Bitmap chosen=current[0];
                if (chosen==null) return;
                img.setImageDrawable(null);
                checkerView.setImageDrawable(null);
                work.execute(()->{
                    try {
                        File out=customCharFile();
                        File tmp=new File(getFilesDir(),"custom_char.tmp");
                        try (FileOutputStream fos=new FileOutputStream(tmp)) {
                            if (!chosen.compress(Bitmap.CompressFormat.PNG,100,fos))
                                throw new IOException("保存人物失败");
                        }
                        if (out.exists()) out.delete();
                        if (!tmp.renameTo(out)) throw new IOException("写入人物失败");
                        charPreset="";
                        charX=Picture.SIDE/2f; charY=390f; charScale=1f; charFlip=false;
                        final Picture next=makePicture();
                        runOnUiThread(()->{
                            if (isDestroyed() || isFinishing()) return;
                            picture=next;
                            remember();
                            stage.invalidate();
                            toast("小猫人物已添加，可直接拖动缩放");
                        });
                    } catch (Throwable e) {
                        android.util.Log.e("Kitten","Char save error",e);
                        runOnUiThread(()->{ if (!isDestroyed()) toast("保存失败："+e.getMessage()); });
                    }
                });
            }).create();
        dialog.setCancelable(true);
        dialog.setOnCancelListener(d->{
            gen[0]++;
            img.setImageDrawable(null);
            checkerView.setImageDrawable(null);
        });
        dialog.show();
    }
    @Override protected void onActivityResult(int req,int res,Intent data) {
        super.onActivityResult(req,res,data);
        if ((req!=REQ_IMAGE && req!=REQ_CHAR) || res!=RESULT_OK || data==null || data.getData()==null) return;
        final Uri uri=data.getData();
        if (req==REQ_CHAR) {
            busy=true;
            hint.setText("正在读取小猫图片…");
            work.execute(()->{
                try {
                    final Bitmap src=decodeOriented(uri,512);
                    runOnUiThread(()->{
                        busy=false;
                        resetHint();
                        if (!isDestroyed() && !isFinishing()) showCutoutDialog(src);
                    });
                } catch (Throwable e) {
                    android.util.Log.e("Kitten","Char load error",e);
                    runOnUiThread(()->{
                        busy=false;
                        resetHint();
                        if (!isDestroyed()) toast("图片读取失败："+e.getMessage());
                    });
                }
            });
            return;
        }
        busy=true;
        hint.setText("正在处理图片…");
        work.execute(()->{
            try {
                saveCustomBackground(uri);
                bgScale=1f; bgOffsetX=0f; bgOffsetY=0f;
                final Picture next=makePicture();
                runOnUiThread(()->{
                    picture=next;
                    busy=false;
                    remember();
                    resetHint();
                    stage.invalidate();
                    toast("背景已更换，可直接拖动或双指缩放");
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
        hint.setTextColor(DANGER);
        hint.setBackground(pill(DANGER_SOFT,12));
        hint.setOnClickListener(v->{
            if (busy || bubbles.size()>=12) return;
            stop(); index=Math.min(old,bubbles.size()); bubbles.add(index,deleted); bind(); resetHint();
        });
        hint.removeCallbacks(reset); hint.postDelayed(reset,5000);
    }
    final Runnable reset=this::resetHint;
    void resetHint() {
        hint.setText("拖动气泡 / 小猫 / 背景 · 双指缩放");
        hint.setTextColor(MUTED);
        hint.setBackground(null);
        hint.setOnClickListener(null);
    }
    void enable(boolean enabled) {
        play.setEnabled(enabled); save.setEnabled(enabled);
        play.setAlpha(enabled?1f:0.55f);
        save.setAlpha(enabled?1f:0.55f);
    }
    void hideKeyboard() {
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(input.getWindowToken(),0);
        input.clearFocus();
    }
    void chooseVoice() {
        stop();
        dialogBuilder().setTitle("音色风格")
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
            player.play(); play.setText("停止"); setStartIcon(play,R.drawable.ic_stop,6,TEXT); stage.invalidate();
        } catch(Exception e) {stop();toast(e.getMessage());}
    }
    void stop() {
        if(player!=null) {
            try { player.release(); } catch (Throwable ignored) {}
            player=null;
        }
        playing=null;
        if (play!=null) { play.setText("播放预览"); setStartIcon(play,R.drawable.ic_play,6,TEXT); }
        if (stage!=null) stage.invalidate();
    }
    void chooseExport() {
        stop(); hideKeyboard();
        dialogBuilder().setTitle("导出格式")
            .setItems(new String[]{"MP4 视频（带语音）","GIF 动图（表情包，无声）"},(d,which)->{
                if (which==0) export(false);
                else export(true);
            }).show();
    }
    void export(final boolean asGif) {
        stop(); hideKeyboard();
        final Speech.Movie movie;
        try { movie=speech.prepare(bubbles,voiceStyle); }
        catch(Exception e) {toast(e.getMessage());return;}
        busy=true; enable(false);
        input.setEnabled(false); input.setBackground(inputBackground(false,false));
        setStartIcon(save,0,0,Color.WHITE); save.setText("导出中 0%"); save.setPadding(dp(14),0,dp(14),0);
        work.execute(()->{
            try {
                final Uri uri=asGif ? publishGif(movie) : publish(movie);
                runOnUiThread(()->{
                    if (isDestroyed()) return;
                    dialogBuilder().setTitle("已保存到相册")
                        .setMessage(asGif?"GIF 已保存在 Pictures / 猫猫说 文件夹中。":"视频在 Movies / 猫猫说 文件夹中。")
                        .setNegativeButton("完成",null).setPositiveButton(asGif?"查看动图":"播放视频",(d,k)->{
                            try {startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri,asGif?"image/gif":"video/mp4")
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));}
                            catch(ActivityNotFoundException e) {toast("请在相册中打开");}
                        }).show();
                });
            } catch(Throwable e) {
                android.util.Log.e("Kitten","Export error",e);
                runOnUiThread(()->{ if (!isDestroyed()) toast("导出失败："+e.getMessage()); });
            } finally {
                runOnUiThread(()->{
                    busy=false; enable(true);
                    input.setEnabled(true); input.setBackground(inputBackground(input.hasFocus(),true));
                    setStartIcon(save,R.drawable.ic_export,6,Color.WHITE);
                    save.setText("导出"); save.setPadding(dp(14),0,dp(14),dp(2));
                });
            }
        });
    }
    Uri publishGif(Speech.Movie movie) throws IOException {
        final int side=360, fps=12;
        final int delayCs=Math.round(100f/fps); // ~80ms per frame
        final int stepSamples=Speech.RATE/fps;
        final int totalFrames=Math.max(1,(movie.samples()+stepSamples-1)/stepSamples);
        File file=File.createTempFile("clip",".gif",getCacheDir());
        Bitmap frameBmp=Bitmap.createBitmap(side,side,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(frameBmp);
        canvas.scale(side/(float)Picture.SIDE,side/(float)Picture.SIDE);
        int[] pixels=new int[side*side];
        try {
            Picture exportPic=makePicture();
            try (FileOutputStream fos=new FileOutputStream(file)) {
                GifEncoder gif=new GifEncoder(fos,side,side);
                for (int i=0;i<totalFrames;i++) {
                    if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                    exportPic.draw(canvas,movie,i*stepSamples);
                    frameBmp.getPixels(pixels,0,side,0,0,side,side);
                    gif.addFrame(pixels,delayCs);
                    final int pct=(i+1)*98/totalFrames;
                    runOnUiThread(()->save.setText("导出中 "+pct+"%"));
                }
                gif.finish();
            }
            ContentResolver cr=getContentResolver();
            ContentValues values=new ContentValues();
            values.put(MediaStore.Images.Media.DISPLAY_NAME,"猫猫说_"+System.currentTimeMillis()+".gif");
            values.put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/猫猫说");
            values.put(MediaStore.Images.Media.MIME_TYPE,"image/gif");
            values.put(MediaStore.Images.Media.IS_PENDING,1);
            Uri uri=cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);
            if (uri==null) throw new IOException("无法创建 GIF 文件");
            try {
                try (InputStream in=new FileInputStream(file);OutputStream out=cr.openOutputStream(uri)) {
                    byte[] buffer=new byte[65536]; int n;
                    while ((n=in.read(buffer))!=-1) out.write(buffer,0,n);
                }
                values.clear(); values.put(MediaStore.Images.Media.IS_PENDING,0);
                if (cr.update(uri,values,null,null)!=1) throw new IOException("GIF 未保存");
                return uri;
            } catch (Exception e) { cr.delete(uri,null,null); throw e; }
        } finally {
            frameBmp.recycle();
            file.delete();
        }
    }
    Uri publish(Speech.Movie movie) throws IOException {
        File file=File.createTempFile("clip",".mp4",getCacheDir());
        try {
            // Separate Paint/Canvas state for the worker.
            Picture exportPic=makePicture();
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
            .putFloat("char_x",charX)
            .putFloat("char_y",charY)
            .putFloat("char_scale",charScale)
            .putBoolean("char_flip",charFlip)
            .putString("char_preset",charPreset)
            .apply();
    }
    void restore() {
        try {
            SharedPreferences sp=getPreferences(0);
            voiceStyle=Math.max(0,Math.min(Speech.STYLE_NAMES.length-1,sp.getInt("voice_style",Speech.STYLE_CUTE)));
            bgScale=Math.max(1f,Math.min(3f,sp.getFloat("bg_scale",1f)));
            bgOffsetX=sp.getFloat("bg_ox",0f);
            bgOffsetY=sp.getFloat("bg_oy",0f);
            charX=sp.getFloat("char_x",Picture.SIDE/2f);
            charY=sp.getFloat("char_y",390f);
            charScale=Math.max(0.3f,Math.min(2.4f,sp.getFloat("char_scale",1f)));
            charFlip=sp.getBoolean("char_flip",false);
            charPreset=sp.getString("char_preset","");
            JSONArray data=new JSONArray(sp.getString("draft",""));
            for (int i=0;i<data.length();i++) {
                JSONArray a=data.getJSONArray(i);
                float sc=(float)a.optDouble(3,1.0);
                boolean fl=a.optBoolean(4,false);
                bubbles.add(new Speech.Bubble(a.getString(0),a.getInt(1),a.getInt(2),
                    Math.max(0.65f,Math.min(1.5f,sc)),fl));
            }
        } catch(Throwable e) { bubbles.clear(); bubbles.add(new Speech.Bubble(Speech.EXAMPLE,180,97)); }
    }
    @Override protected void onPause() {stop();super.onPause();}
    @Override protected void onDestroy() {work.shutdownNow();super.onDestroy();}

    final class PolaroidFrame extends FrameLayout {
        final View card;
        final Stage inner;
        final int pad=dp(6), edge=dp(2);
        PolaroidFrame(Stage inner) {
            super(MainActivity.this);
            this.inner=inner;
            card=new FrameLayout(MainActivity.this);
            card.setBackground(cardBg(CARD,CARD_BORDER,22));
            card.setPadding(pad,pad,pad,pad+edge);
            ((FrameLayout)card).addView(inner,new FrameLayout.LayoutParams(-1,-1));
            FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER);
            addView(card,lp);
        }
        @Override protected void onMeasure(int wSpec, int hSpec) {
            int maxW=MeasureSpec.getSize(wSpec);
            int maxH=MeasureSpec.getSize(hSpec);
            int stageSide=Math.max(0,Math.min(maxW-pad*2,maxH-pad*2-edge));
            int cardW=stageSide+pad*2;
            int cardH=stageSide+pad*2+edge;
            inner.measure(MeasureSpec.makeMeasureSpec(stageSide,MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(stageSide,MeasureSpec.EXACTLY));
            card.measure(MeasureSpec.makeMeasureSpec(cardW,MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(cardH,MeasureSpec.EXACTLY));
            setMeasuredDimension(maxW,maxH);
        }
    }

    final class Stage extends View {
        static final int LAYER_BG=0, LAYER_CHAR=1, LAYER_BUBBLE=2;
        float offsetX,offsetY,lastX,lastY;
        boolean dragging,scaling;
        int activeLayer=LAYER_BG;
        final ScaleGestureDetector pincher;
        boolean hitBubble(float x, float y) {
            if (bubbles.isEmpty()) return false;
            Speech.Bubble b=bubbles.get(index);
            return Math.abs(x-b.x)<102*b.scale && Math.abs(y-b.y)<96*b.scale;
        }
        int pickLayer(float x, float y) {
            if (hitBubble(x,y)) return LAYER_BUBBLE;
            if (picture.hitCharacter(x,y)) return LAYER_CHAR;
            return LAYER_BG;
        }
        Stage() {
            super(MainActivity.this);
            setContentDescription("小猫预览，可直接拖动或缩放气泡、小猫和背景");
            setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0,0,view.getWidth(),view.getHeight(),dp(16));
                }
            });
            setClipToOutline(true);
            pincher=new ScaleGestureDetector(MainActivity.this,new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override public boolean onScaleBegin(ScaleGestureDetector d) {
                    if (busy || player!=null) return false;
                    float fx=d.getFocusX()*576/getWidth(), fy=d.getFocusY()*576/getHeight();
                    activeLayer=pickLayer(fx,fy);
                    scaling=true; dragging=false;
                    return true;
                }
                @Override public boolean onScale(ScaleGestureDetector d) {
                    float factor=d.getScaleFactor();
                    if (activeLayer==LAYER_BUBBLE && !bubbles.isEmpty()) {
                        Speech.Bubble b=bubbles.get(index);
                        b.scale=Math.max(0.65f,Math.min(1.5f,b.scale*factor));
                    } else if (activeLayer==LAYER_CHAR && picture.character!=null) {
                        picture.setCharacterTransform(charX,charY,charScale*factor,charFlip);
                        charScale=picture.charScale;
                    } else {
                        picture.setBackgroundTransform(bgScale*factor,bgOffsetX,bgOffsetY);
                        bgScale=picture.bgScale; bgOffsetX=picture.bgOffsetX; bgOffsetY=picture.bgOffsetY;
                    }
                    invalidate();
                    return true;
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
            if (player!=null) {
                int sample=player.getPlaybackHeadPosition();
                picture.draw(c,playing,sample);
                if (sample>=playing.samples()) stop();
                else postInvalidateOnAnimation();
            } else {
                picture.background(c);
                picture.characterLayer(c,0);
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
            switch(e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if(player!=null) {stop();return true;}
                    activeLayer=pickLayer(x,y);
                    if (activeLayer==LAYER_BUBBLE) {
                        Speech.Bubble b=bubbles.get(index);
                        offsetX=x-b.x; offsetY=y-b.y;
                    } else if (activeLayer==LAYER_CHAR) {
                        offsetX=x-charX; offsetY=y-charY;
                        hideKeyboard();
                    } else {
                        lastX=x; lastY=y;
                        hideKeyboard();
                    }
                    dragging=true;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (dragging && e.getPointerCount()==1) {
                        if (activeLayer==LAYER_BUBBLE && !bubbles.isEmpty()) {
                            Speech.Bubble b=bubbles.get(index);
                            b.x=Math.max(80,Math.min(496,x-offsetX));
                            b.y=Math.max(60,Math.min(480,y-offsetY));
                        } else if (activeLayer==LAYER_CHAR && picture.character!=null) {
                            picture.setCharacterTransform(x-offsetX,y-offsetY,charScale,charFlip);
                            charX=picture.charX; charY=picture.charY;
                        } else {
                            picture.setBackgroundTransform(bgScale,bgOffsetX+(x-lastX),bgOffsetY+(y-lastY));
                            bgOffsetX=picture.bgOffsetX; bgOffsetY=picture.bgOffsetY;
                            lastX=x; lastY=y;
                        }
                        invalidate();
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    dragging=false; remember(); break;
            }
            return true;
        }
    }
}
