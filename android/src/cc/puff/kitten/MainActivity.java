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
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import org.json.*;
import java.text.SimpleDateFormat;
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
            // Soft warm linen light theme inspired by Miuix / KernelSU-Style-UI-Kit.
            BG=0xfff7f3ec; CARD=0xfffffdf9; CARD_BORDER=0xffe8e1d5; DIVIDER=0xffefeae0;
            TEXT=0xff1e1b16; MUTED=0xff787166;
            ACCENT=0xff2e6f54; ACCENT_SOFT=0xffe3efe8;
            TONAL=0xffefeae1; DANGER=0xffb54742; DANGER_SOFT=0xfffbeae8; RIPPLE=0x1a000000;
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
    int index=0, voiceStyle=Speech.STYLE_CUTE, aspectIndex=0;
    float bgScale=1f, bgOffsetX=0f, bgOffsetY=0f;
    float charX=Picture.SIDE/2f, charY=390f, charScale=1f;
    boolean charFlip=false, whiteCanvas=false;
    String charPreset="";
    volatile Speech speech;
    Picture picture;
    ScrollView scrollRoot;
    FrameLayout stageCard;
    LinearLayout editorCard, historyList;
    Stage stage;
    EditText input;
    LinearLayout tabs, actions, root;
    TextView count, play, save, hint, voiceBtn, aspectBtn, fontBtn, historyCount;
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

    static final class SheetItem {
        final String title, subtitle;
        final int iconRes;
        final boolean danger;
        final Runnable action;
        SheetItem(String title, String subtitle, int iconRes, boolean danger, Runnable action) {
            this.title=title; this.subtitle=subtitle; this.iconRes=iconRes;
            this.danger=danger; this.action=action;
        }
    }
    void showSheet(String title, List<SheetItem> items, int selectedIndex) {
        final Dialog d=new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout sheet=new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(CARD);
        float r=dp(24);
        bg.setCornerRadii(new float[]{r,r,r,r,0,0,0,0});
        sheet.setBackground(bg);
        sheet.setPadding(dp(16),dp(10),dp(16),dp(20));

        // Top handle pill
        View handle=new View(this);
        handle.setBackground(pill(CARD_BORDER,3));
        LinearLayout.LayoutParams hlp=new LinearLayout.LayoutParams(dp(38),dp(4));
        hlp.gravity=Gravity.CENTER_HORIZONTAL;
        hlp.bottomMargin=dp(12);
        sheet.addView(handle,hlp);

        TextView head=text(title,16.5f,TEXT,true);
        head.setPadding(dp(8),0,dp(8),dp(10));
        sheet.addView(head,-1,-2);

        LinearLayout listWrap=new LinearLayout(this);
        listWrap.setOrientation(LinearLayout.VERTICAL);
        listWrap.setBackground(cardBg(darkMode?0xff21252d:0xfff7f3ec,CARD_BORDER,18));
        listWrap.setPadding(dp(4),dp(4),dp(4),dp(4));

        for (int i=0;i<items.size();i++) {
            final SheetItem item=items.get(i);
            final boolean sel=i==selectedIndex;
            LinearLayout rView=row();
            rView.setPadding(dp(12),dp(12),dp(12),dp(12));
            int rowBg=sel ? ACCENT_SOFT : Color.TRANSPARENT;
            rView.setBackground(rippleBg(rowBg,14));
            rView.setClickable(true); rView.setFocusable(true);
            if (item.iconRes!=0) {
                ImageView iv=new ImageView(this);
                Drawable dr=getDrawable(item.iconRes);
                if (dr!=null) {
                    dr=dr.mutate();
                    dr.setTint(item.danger?DANGER:(sel?ACCENT:TEXT));
                    iv.setImageDrawable(dr);
                }
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                rView.addView(iv,dp(20),dp(20));
                gap(rView,12);
            }
            LinearLayout textCol=new LinearLayout(this);
            textCol.setOrientation(LinearLayout.VERTICAL);
            TextView tv=text(item.title,14.5f,item.danger?DANGER:(sel?ACCENT:TEXT),sel || !item.danger);
            textCol.addView(tv);
            if (item.subtitle!=null && !item.subtitle.isEmpty()) {
                TextView sub=text(item.subtitle,11.5f,MUTED,false);
                sub.setPadding(0,dp(2),0,0);
                textCol.addView(sub);
            }
            rView.addView(textCol,new LinearLayout.LayoutParams(0,-2,1));
            if (sel) {
                View dot=new View(this);
                dot.setBackground(pill(ACCENT,6));
                rView.addView(dot,dp(10),dp(10));
            }
            rView.setOnClickListener(v->{
                d.dismiss();
                if (item.action!=null) item.action.run();
            });
            listWrap.addView(rView,-1,-2);
            if (i+1<items.size() && !sel && (i+1!=selectedIndex)) {
                View div=hairline();
                LinearLayout.LayoutParams dlp=new LinearLayout.LayoutParams(-1,1);
                dlp.setMargins(dp(12),0,dp(12),0);
                listWrap.addView(div,dlp);
            }
        }
        sheet.addView(listWrap,-1,-2);

        d.setContentView(sheet);
        Window dw=d.getWindow();
        if (dw!=null) {
            dw.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dw.setGravity(Gravity.BOTTOM);
            dw.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT);
            dw.setDimAmount(darkMode?0.6f:0.35f);
        }
        sheet.setTranslationY(dp(90));
        sheet.setAlpha(0.2f);
        d.show();
        sheet.animate().translationY(0).alpha(1f).setDuration(200)
            .setInterpolator(new DecelerateInterpolator(2.0f)).start();
    }
    File customBgFile() { return new File(getFilesDir(),"custom_bg.jpg"); }
    File customCharFile() { return new File(getFilesDir(),"custom_char.png"); }
    File historyDir() {
        File dir=new File(getFilesDir(),"history");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }
    File historyMetaFile() { return new File(historyDir(),"history.json"); }
    Picture makePicture() throws IOException {
        Picture p=new Picture(getAssets(),customBgFile(),customCharFile(),charPreset);
        p.whiteCanvas=whiteCanvas;
        p.setAspect(aspectIndex);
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
        scrollRoot=new ScrollView(this);
        scrollRoot.setBackgroundColor(BG);
        scrollRoot.setVerticalScrollBarEnabled(false);
        scrollRoot.setFillViewport(true);

        root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(16),0,dp(16),dp(24));

        // Top editor page (~1 screen tall) so history sits cleanly below the fold.
        LinearLayout editorPage=new LinearLayout(this);
        editorPage.setOrientation(LinearLayout.VERTICAL);
        editorPage.setGravity(Gravity.CENTER_HORIZONTAL);
        int usableH=getResources().getDisplayMetrics().heightPixels-dp(68);
        editorPage.setMinimumHeight(Math.max(dp(560),usableH));

        scrollRoot.setOnApplyWindowInsetsListener((v,insets)->{
            int top, bottom;
            if (Build.VERSION.SDK_INT>=30) {
                Insets bars=insets.getInsets(WindowInsets.Type.systemBars());
                top=bars.top; bottom=bars.bottom;
            } else {
                top=insets.getSystemWindowInsetTop();
                bottom=insets.getSystemWindowInsetBottom();
            }
            root.setPadding(dp(16),top+dp(4),dp(16),dp(24)+bottom);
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
        editorPage.addView(header,-1,dp(54));

        stage=new Stage();
        stageCard=new FrameLayout(this);
        stageCard.setBackground(cardBg(CARD,CARD_BORDER,22));
        stageCard.setPadding(dp(6),dp(6),dp(6),dp(6));
        stageCard.addView(stage,new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER));
        editorPage.addView(stageCard,new LinearLayout.LayoutParams(-1,dp(316)));

        LinearLayout hintWrap=row();
        hintWrap.setGravity(Gravity.CENTER);
        hint=text("拖动气泡 / 小猫 / 背景 · 双指缩放",12,MUTED,false);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(dp(12),0,dp(12),0);
        hintWrap.addView(hint,-2,dp(24));
        editorPage.addView(hintWrap,-1,dp(28));

        // Unified Miuix / KernelSU-style editor card.
        editorCard=new LinearLayout(this);
        editorCard.setOrientation(LinearLayout.VERTICAL);
        editorCard.setBackground(cardBg(CARD,CARD_BORDER,20));

        LinearLayout bar=row();
        bar.setPadding(dp(10),dp(6),dp(8),dp(6));
        HorizontalScrollView scroll=new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        tabs=row(); scroll.addView(tabs);
        bar.addView(scroll,grow(34));
        gap(bar,6);
        fontBtn=button("字号",TONAL,TEXT,16,10,this::showFontSizeSheet);
        fontBtn.setTextSize(12); fontBtn.setMinHeight(dp(34));
        bar.addView(fontBtn,-2,dp(34));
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
        help.setPadding(dp(12),dp(6),dp(14),dp(6));
        aspectBtn=button(Picture.ASPECT_NAMES[aspectIndex]+" ▾",TONAL,TEXT,14,10,this::chooseAspect);
        aspectBtn.setTextSize(12);
        aspectBtn.setMinHeight(dp(28));
        help.addView(aspectBtn,-2,dp(28));
        gap(help,6);
        voiceBtn=button(Speech.STYLE_NAMES[voiceStyle]+" ▾",ACCENT_SOFT,ACCENT,14,10,this::chooseVoice);
        voiceBtn.setTextSize(12);
        voiceBtn.setMinHeight(dp(28));
        setStartIcon(voiceBtn,R.drawable.ic_voice,5,ACCENT);
        help.addView(voiceBtn,-2,dp(28));
        help.addView(new Space(this),new LinearLayout.LayoutParams(0,1,1));
        count=text("",12,MUTED,false); help.addView(count);
        editorCard.addView(help,-1,dp(40));
        editorPage.addView(editorCard,-1,-2);

        gap(editorPage,12);
        actions=row();
        play=button("播放预览",TONAL,TEXT,26,12,this::preview);
        play.setTextSize(15);
        setStartIcon(play,R.drawable.ic_play,6,TEXT);
        save=button("导出",ACCENT,Color.WHITE,26,14,this::chooseExport);
        save.setTextSize(15);
        setStartIcon(save,R.drawable.ic_export,6,Color.WHITE);
        actions.addView(play,grow(52)); gap(actions,10);
        actions.addView(save,new LinearLayout.LayoutParams(0,dp(52),1.45f));
        editorPage.addView(actions,-1,dp(52));

        TextView scrollCue=text("↓  下滑查看历史生成模板",11.5f,MUTED,false);
        scrollCue.setGravity(Gravity.CENTER);
        scrollCue.setPadding(0,dp(12),0,dp(6));
        editorPage.addView(scrollCue,-1,-2);

        root.addView(editorPage,-1,-2);

        // History templates section (below the fold).
        LinearLayout historyHead=row();
        historyHead.setPadding(dp(4),dp(14),dp(4),dp(10));
        historyHead.addView(text("历史生成",17,TEXT,true),grow(30));
        historyCount=text("",12,MUTED,false);
        historyHead.addView(historyCount);
        root.addView(historyHead,-1,-2);

        historyList=new LinearLayout(this);
        historyList.setOrientation(LinearLayout.VERTICAL);
        root.addView(historyList,-1,-2);

        scrollRoot.addView(root,-1,-2);
        setContentView(scrollRoot);
        scrollRoot.post(this::applySystemBars);
        refreshHistory();
        flipIconBtn=flipIb;
        removeIconBtn=removeIb;
        expandHitArea(voiceBtn,44);
        bind();
        enable(false);
        work.execute(()->{
            try {
                InputStream doomerIn=null;
                try { doomerIn=getAssets().open("voice_doomer.bin"); } catch (IOException ignored) {}
                speech=new Speech(getAssets().open("reading.txt"),getAssets().open("voice.bin"),doomerIn);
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
        if (fontBtn!=null) fontBtn.setVisibility(bubbles.isEmpty()?View.GONE:View.VISIBLE);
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
        List<SheetItem> items=new ArrayList<>();
        String[] subs={"跟随手机系统深浅色","暖白米色背景","柔和暗夜模式"};
        for (int i=0;i<THEME_NAMES.length;i++) {
            final int w=i;
            items.add(new SheetItem(THEME_NAMES[i],subs[i],0,false,()->{
                if (w==themeMode) return;
                themeMode=w;
                getPreferences(0).edit().putInt("theme_mode",themeMode).apply();
                recreate();
            }));
        }
        showSheet("外观主题",items,themeMode);
    }
    void chooseAspect() {
        stop();
        List<SheetItem> items=new ArrayList<>();
        String[] subs={"正方形 · 适合头像/表情包","横屏经典比例","竖屏卡片 · 适合图文","宽屏视频比例","竖屏短视频 · 抖音/快手"};
        for (int i=0;i<Picture.ASPECT_NAMES.length;i++) {
            final int idx=i;
            items.add(new SheetItem(Picture.ASPECT_NAMES[i],subs[i],0,false,()->{
                aspectIndex=idx;
                picture.setAspect(idx);
                bgScale=picture.bgScale; bgOffsetX=picture.bgOffsetX; bgOffsetY=picture.bgOffsetY;
                charX=picture.charX; charY=picture.charY;
                // Keep bubble inside the new canvas bounds.
                for (Speech.Bubble b:bubbles) {
                    b.x=Math.max(70,Math.min(picture.canvasW-70,b.x));
                    b.y=Math.max(54,Math.min(picture.canvasH-54,b.y));
                }
                aspectBtn.setText(Picture.ASPECT_NAMES[aspectIndex]+" ▾");
                stage.requestLayout();
                stage.invalidate();
                remember();
            }));
        }
        showSheet("画幅比例",items,aspectIndex);
    }
    void chooseMedia() {
        stop(); hideKeyboard();
        List<SheetItem> items=new ArrayList<>();
        items.add(new SheetItem("上传小猫人物","支持透明 PNG 或本地自动抠图",R.drawable.ic_voice,false,()->openPicker(REQ_CHAR)));
        String[] presets=listCharPresets();
        if (presets.length>0) {
            items.add(new SheetItem("选择预设小猫","使用内置透明小猫贴纸",R.drawable.ic_image,false,()->chooseCharPreset(presets)));
        }
        if (picture.character!=null) {
            items.add(new SheetItem("翻转小猫人物","左右镜像小猫朝向",R.drawable.ic_flip,false,()->{
                charFlip=!charFlip;
                picture.setCharacterTransform(charX,charY,charScale,charFlip);
                remember(); stage.invalidate();
            }));
            items.add(new SheetItem("清除小猫人物","移除独立人物图层",R.drawable.ic_trash,true,this::clearCharacter));
        }
        items.add(new SheetItem("上传背景图片","保留原图比例，支持自由缩放取景",R.drawable.ic_image,false,()->openPicker(REQ_IMAGE)));
        items.add(new SheetItem(whiteCanvas?"关闭纯白画板":"使用纯白画板",whiteCanvas?"恢复背景图片显示":"不要背景图，纯白底色方便做表情包",R.drawable.ic_image,false,()->{
            whiteCanvas=!whiteCanvas;
            picture.whiteCanvas=whiteCanvas;
            remember(); stage.invalidate();
            toast(whiteCanvas?"已切换为纯白画板":"已恢复背景图片");
        }));
        if (customBgFile().isFile() || whiteCanvas) {
            items.add(new SheetItem("恢复默认背景","切回雨窗小猫默认背景",R.drawable.ic_image,false,this::resetBackground));
        }
        showSheet("图层素材",items,-1);
    }
    void chooseCharPreset(String[] presets) {
        List<SheetItem> items=new ArrayList<>();
        int sel=-1;
        for (int i=0;i<presets.length;i++) {
            final String p=presets[i];
            if (p.equals(charPreset)) sel=i;
            int dot=p.lastIndexOf('.');
            String label=dot>0 ? p.substring(0,dot) : p;
            items.add(new SheetItem(label,null,R.drawable.ic_image,false,()->{
                charPreset=p;
                charX=picture.canvasW/2f; charY=picture.canvasH*0.66f; charScale=1f; charFlip=false;
                customCharFile().delete();
                remember();
                try { picture=makePicture(); stage.invalidate(); toast("已切换小猫人物"); }
                catch (IOException e) { toast("加载失败："+e.getMessage()); }
            }));
        }
        showSheet("选择预设小猫",items,sel);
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
        whiteCanvas=false;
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
    void showFontSizeSheet() {
        if (bubbles.isEmpty()) return;
        stop(); hideKeyboard();
        final Speech.Bubble b=bubbles.get(index);
        final Dialog d=new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout sheet=new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(CARD);
        float r=dp(24);
        bg.setCornerRadii(new float[]{r,r,r,r,0,0,0,0});
        sheet.setBackground(bg);
        sheet.setPadding(dp(18),dp(10),dp(18),dp(22));

        View handle=new View(this);
        handle.setBackground(pill(CARD_BORDER,3));
        LinearLayout.LayoutParams hlp=new LinearLayout.LayoutParams(dp(38),dp(4));
        hlp.gravity=Gravity.CENTER_HORIZONTAL;
        hlp.bottomMargin=dp(12);
        sheet.addView(handle,hlp);

        LinearLayout headRow=row();
        headRow.addView(text("文字字号",16.5f,TEXT,true),grow(28));
        final TextView pctLabel=text(Math.round(b.fontScale*100)+"%",14,ACCENT,true);
        headRow.addView(pctLabel);
        sheet.addView(headRow,-1,-2);
        gap(sheet,12);

        final SeekBar slider=new SeekBar(this);
        slider.setMax(75); // 70% .. 145%
        slider.setProgress(Math.max(0,Math.min(75,Math.round(b.fontScale*100)-70)));
        slider.getProgressDrawable().setTint(ACCENT);
        slider.getThumb().setTint(ACCENT);
        sheet.addView(slider,-1,dp(36));
        gap(sheet,10);

        final String[] pNames={"小 80%","标准 100%","大 120%","特大 135%"};
        final float[] pVals={0.80f,1.00f,1.20f,1.35f};
        LinearLayout presetRow=row();
        final TextView[] pills=new TextView[pNames.length];
        Runnable paintPills=()->{
            int curPct=Math.round(b.fontScale*100);
            for (int i=0;i<pills.length;i++) {
                boolean sel=Math.abs(curPct-Math.round(pVals[i]*100))<=2;
                pills[i].setBackground(rippleBg(sel?ACCENT:TONAL,14));
                pills[i].setTextColor(sel?Color.WHITE:TEXT);
            }
        };
        for (int i=0;i<pNames.length;i++) {
            final float val=pVals[i];
            TextView p=text(pNames[i],12.5f,TEXT,true);
            p.setGravity(Gravity.CENTER);
            p.setPadding(dp(4),dp(8),dp(4),dp(8));
            p.setClickable(true); p.setFocusable(true);
            p.setOnClickListener(v->{
                b.fontScale=val;
                slider.setProgress(Math.round(val*100)-70);
                pctLabel.setText(Math.round(val*100)+"%");
                paintPills.run();
                stage.invalidate();
                remember();
            });
            pills[i]=p;
            presetRow.addView(p,new LinearLayout.LayoutParams(0,-2,1));
            if (i+1<pNames.length) gap(presetRow,6);
        }
        paintPills.run();
        sheet.addView(presetRow,-1,-2);

        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!fromUser) return;
                int pct=70+progress;
                b.fontScale=pct/100f;
                pctLabel.setText(pct+"%");
                paintPills.run();
                stage.invalidate();
            }
            public void onStartTrackingTouch(SeekBar sb) {}
            public void onStopTrackingTouch(SeekBar sb) { remember(); }
        });

        d.setContentView(sheet);
        Window dw=d.getWindow();
        if (dw!=null) {
            dw.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dw.setGravity(Gravity.BOTTOM);
            dw.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT);
            dw.setDimAmount(0.18f); // Light dim so live preview text remains clearly visible!
        }
        sheet.setTranslationY(dp(80));
        sheet.setAlpha(0.25f);
        d.show();
        sheet.animate().translationY(0).alpha(1f).setDuration(180)
            .setInterpolator(new DecelerateInterpolator(2f)).start();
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
                whiteCanvas=false;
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
        Bitmap scaled=decodeOriented(uri,1080);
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
        List<SheetItem> items=new ArrayList<>();
        String[] subs={"默认音高与节奏，含糊软萌","更高更轻快，奶音感更强","更低更慢，呆萌憨憨感","低沉丧感，俄系 lo-fi 男低音"};
        for (int i=0;i<Speech.STYLE_NAMES.length;i++) {
            final int w=i;
            items.add(new SheetItem(Speech.STYLE_NAMES[i],subs[i],R.drawable.ic_voice,false,()->{
                voiceStyle=w;
                voiceBtn.setText(Speech.STYLE_NAMES[voiceStyle]+" ▾");
                remember();
            }));
        }
        showSheet("音色风格",items,voiceStyle);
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
        List<SheetItem> items=new ArrayList<>();
        String mp4Size=Picture.EXPORT_W[aspectIndex]+"×"+Picture.EXPORT_H[aspectIndex];
        String gifSize=Picture.GIF_W[aspectIndex]+"×"+Picture.GIF_H[aspectIndex];
        items.add(new SheetItem("MP4 视频（带语音）",mp4Size+" · 30 FPS · 保存到 Movies/猫猫说",R.drawable.ic_play,false,()->export(false)));
        items.add(new SheetItem("GIF 动图（无声表情包）",gifSize+" · 12 FPS · 无限循环 · Pictures/猫猫说",R.drawable.ic_export,false,()->export(true)));
        showSheet("导出格式",items,-1);
    }
    void copyFile(File src, File dst) throws IOException {
        try (InputStream in=new FileInputStream(src); OutputStream out=new FileOutputStream(dst)) {
            byte[] buf=new byte[32768]; int n;
            while ((n=in.read(buf))!=-1) out.write(buf,0,n);
        }
    }
    void recordHistory(Speech.Movie movie, String format) {
        try {
            long id=System.currentTimeMillis();
            File dir=historyDir();
            // Render clean thumbnail snapshot matching the active aspect ratio.
            Picture snapPic=makePicture();
            int tw=240;
            int th=Math.max(120,Math.round(tw*snapPic.canvasH/(float)snapPic.canvasW));
            Bitmap thumb=Bitmap.createBitmap(tw,th,Bitmap.Config.ARGB_8888);
            Canvas c=new Canvas(thumb);
            c.scale(tw/(float)snapPic.canvasW,th/(float)snapPic.canvasH);
            int previewSample=movie.pages.isEmpty()?0:Math.min(movie.samples()-1,movie.pages.get(0).end-1);
            snapPic.draw(c,movie,Math.max(0,previewSample));
            try (FileOutputStream fos=new FileOutputStream(new File(dir,"thumb_"+id+".jpg"))) {
                thumb.compress(Bitmap.CompressFormat.JPEG,85,fos);
            }
            thumb.recycle();
            boolean hasBg=customBgFile().isFile();
            if (hasBg) copyFile(customBgFile(),new File(dir,"bg_"+id+".jpg"));
            boolean hasChar=customCharFile().isFile() && charPreset.isEmpty();
            if (hasChar) copyFile(customCharFile(),new File(dir,"char_"+id+".png"));

            JSONArray arr=new JSONArray();
            if (historyMetaFile().isFile()) {
                try (InputStream in=new FileInputStream(historyMetaFile())) {
                    ByteArrayOutputStream baos=new ByteArrayOutputStream();
                    byte[] buf=new byte[8192]; int n;
                    while ((n=in.read(buf))!=-1) baos.write(buf,0,n);
                    arr=new JSONArray(baos.toString("UTF-8"));
                } catch (Throwable ignored) {}
            }
            JSONArray bs=new JSONArray();
            for (Speech.Bubble b:bubbles) {
                bs.put(new JSONArray().put(b.text).put((int)b.x).put((int)b.y)
                    .put(Math.round(b.scale*100)/100.0).put(b.flip)
                    .put(Math.round(b.fontScale*100)/100.0));
            }
            JSONObject entry=new JSONObject()
                .put("id",id)
                .put("format",format)
                .put("aspect",aspectIndex)
                .put("voice",voiceStyle)
                .put("bubbles",bs)
                .put("bg_scale",bgScale)
                .put("bg_ox",bgOffsetX)
                .put("bg_oy",bgOffsetY)
                .put("char_x",charX)
                .put("char_y",charY)
                .put("char_scale",charScale)
                .put("char_flip",charFlip)
                .put("char_preset",charPreset)
                .put("has_bg",hasBg)
                .put("has_char",hasChar)
                .put("white_canvas",whiteCanvas);
            JSONArray next=new JSONArray();
            next.put(entry);
            for (int i=0;i<arr.length();i++) {
                if (next.length()<20) next.put(arr.get(i));
                else {
                    long oldId=arr.getJSONObject(i).optLong("id",0);
                    new File(dir,"thumb_"+oldId+".jpg").delete();
                    new File(dir,"bg_"+oldId+".jpg").delete();
                    new File(dir,"char_"+oldId+".png").delete();
                }
            }
            try (FileOutputStream fos=new FileOutputStream(historyMetaFile())) {
                fos.write(next.toString().getBytes("UTF-8"));
            }
        } catch (Throwable e) {
            android.util.Log.w("Kitten","History save failed",e);
        }
    }
    void deleteHistoryEntry(long id) {
        try {
            File dir=historyDir();
            new File(dir,"thumb_"+id+".jpg").delete();
            new File(dir,"bg_"+id+".jpg").delete();
            new File(dir,"char_"+id+".png").delete();
            JSONArray arr=readHistory();
            JSONArray next=new JSONArray();
            for (int i=0;i<arr.length();i++) {
                JSONObject o=arr.getJSONObject(i);
                if (o.optLong("id")!=id) next.put(o);
            }
            try (FileOutputStream fos=new FileOutputStream(historyMetaFile())) {
                fos.write(next.toString().getBytes("UTF-8"));
            }
            refreshHistory();
        } catch (Throwable ignored) {}
    }
    JSONArray readHistory() {
        if (!historyMetaFile().isFile()) return new JSONArray();
        try (InputStream in=new FileInputStream(historyMetaFile())) {
            ByteArrayOutputStream baos=new ByteArrayOutputStream();
            byte[] buf=new byte[8192]; int n;
            while ((n=in.read(buf))!=-1) baos.write(buf,0,n);
            return new JSONArray(baos.toString("UTF-8"));
        } catch (Throwable e) { return new JSONArray(); }
    }
    void loadHistoryTemplate(JSONObject o) {
        stop(); hideKeyboard();
        try {
            long id=o.getLong("id");
            File dir=historyDir();
            File savedBg=new File(dir,"bg_"+id+".jpg");
            if (o.optBoolean("has_bg") && savedBg.isFile()) copyFile(savedBg,customBgFile());
            else customBgFile().delete();
            File savedChar=new File(dir,"char_"+id+".png");
            if (o.optBoolean("has_char") && savedChar.isFile()) copyFile(savedChar,customCharFile());
            else customCharFile().delete();

            aspectIndex=Math.max(0,Math.min(Picture.ASPECT_NAMES.length-1,o.optInt("aspect",0)));
            voiceStyle=Math.max(0,Math.min(Speech.STYLE_NAMES.length-1,o.optInt("voice",0)));
            bgScale=(float)o.optDouble("bg_scale",1.0);
            bgOffsetX=(float)o.optDouble("bg_ox",0.0);
            bgOffsetY=(float)o.optDouble("bg_oy",0.0);
            charX=(float)o.optDouble("char_x",Picture.SIDE/2.0);
            charY=(float)o.optDouble("char_y",390.0);
            charScale=(float)o.optDouble("char_scale",1.0);
            charFlip=o.optBoolean("char_flip",false);
            charPreset=o.optString("char_preset","");
            whiteCanvas=o.optBoolean("white_canvas",false);

            bubbles.clear();
            JSONArray bs=o.getJSONArray("bubbles");
            for (int i=0;i<bs.length();i++) {
                JSONArray a=bs.getJSONArray(i);
                bubbles.add(new Speech.Bubble(a.getString(0),(float)a.getDouble(1),(float)a.getDouble(2),
                    Math.max(0.55f,Math.min(1.85f,(float)a.optDouble(3,1.0))),a.optBoolean(4,false),
                    Math.max(0.7f,Math.min(1.45f,(float)a.optDouble(5,1.0)))));
            }
            if (bubbles.isEmpty()) bubbles.add(new Speech.Bubble(Speech.EXAMPLE,180,97));
            index=0;
            picture=makePicture();
            aspectBtn.setText(Picture.ASPECT_NAMES[aspectIndex]+" ▾");
            voiceBtn.setText(Speech.STYLE_NAMES[voiceStyle]+" ▾");
            stage.requestLayout();
            bind();

            // Silky-fast scroll back up + snappy spring pop transition into the editor.
            scrollRoot.smoothScrollTo(0,0);
            stageCard.setScaleX(0.92f); stageCard.setScaleY(0.92f);
            stageCard.setTranslationY(dp(26)); stageCard.setAlpha(0.55f);
            stageCard.animate().scaleX(1f).scaleY(1f).translationY(0).alpha(1f)
                .setDuration(260).setInterpolator(new OvershootInterpolator(0.9f)).start();
            editorCard.setTranslationY(dp(18)); editorCard.setAlpha(0.65f);
            editorCard.animate().translationY(0).alpha(1f)
                .setDuration(220).setInterpolator(new DecelerateInterpolator(2f)).start();
            toast("已载入模板，可直接编辑");
        } catch (Throwable e) {
            toast("载入模板失败："+e.getMessage());
        }
    }
    void refreshHistory() {
        if (historyList==null) return;
        historyList.removeAllViews();
        JSONArray arr=readHistory();
        if (historyCount!=null) historyCount.setText(arr.length()>0?arr.length()+" 个模板":"");
        if (arr.length()==0) {
            LinearLayout empty=new LinearLayout(this);
            empty.setOrientation(LinearLayout.VERTICAL);
            empty.setGravity(Gravity.CENTER);
            empty.setBackground(cardBg(CARD,CARD_BORDER,20));
            empty.setPadding(dp(20),dp(28),dp(20),dp(28));
            TextView t1=text("还没有历史生成记录",14,TEXT,true);
            t1.setGravity(Gravity.CENTER);
            TextView t2=text("导出 MP4 或 GIF 后会自动保存在这里\n点击即可快速载入并重新编辑",12,MUTED,false);
            t2.setGravity(Gravity.CENTER);
            t2.setPadding(0,dp(6),0,0);
            empty.addView(t1); empty.addView(t2);
            historyList.addView(empty,-1,-2);
            return;
        }
        SimpleDateFormat fmt=new SimpleDateFormat("MM-dd HH:mm",Locale.getDefault());
        File dir=historyDir();
        for (int i=0;i<arr.length();i+=2) {
            LinearLayout pair=row();
            pair.setGravity(Gravity.TOP);
            for (int col=0;col<2;col++) {
                int idx=i+col;
                if (idx>=arr.length()) {
                    pair.addView(new Space(this),new LinearLayout.LayoutParams(0,1,1));
                    continue;
                }
                final JSONObject o=arr.optJSONObject(idx);
                if (o==null) continue;
                final long id=o.optLong("id");
                String format=o.optString("format","MP4");
                int asp=Math.max(0,Math.min(Picture.ASPECT_NAMES.length-1,o.optInt("aspect",0)));
                String title="";
                JSONArray bs=o.optJSONArray("bubbles");
                if (bs!=null && bs.length()>0) {
                    JSONArray first=bs.optJSONArray(0);
                    if (first!=null) title=first.optString(0,"").replace('\n',' ').trim();
                }
                if (title.isEmpty()) title="未命名气泡";
                if (title.length()>14) title=title.substring(0,14)+"…";

                LinearLayout card=new LinearLayout(this);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setBackground(rippleBg(CARD,18));
                card.setForeground(cardBg(Color.TRANSPARENT,CARD_BORDER,18));
                card.setPadding(dp(8),dp(8),dp(8),dp(10));
                card.setClickable(true); card.setFocusable(true);
                card.setOnClickListener(v->loadHistoryTemplate(o));
                card.setOnLongClickListener(v->{
                    List<SheetItem> opts=new ArrayList<>();
                    opts.add(new SheetItem("重新编辑此模板",null,R.drawable.ic_image,false,()->loadHistoryTemplate(o)));
                    opts.add(new SheetItem("删除此记录","不会删除系统相册中的成片",R.drawable.ic_trash,true,()->deleteHistoryEntry(id)));
                    showSheet("历史模板",opts,-1);
                    return true;
                });

                ImageView iv=new ImageView(this);
                File tf=new File(dir,"thumb_"+id+".jpg");
                if (tf.isFile()) {
                    Bitmap tb=BitmapFactory.decodeFile(tf.getPath());
                    if (tb!=null) iv.setImageBitmap(tb);
                }
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setOutlineProvider(new ViewOutlineProvider() {
                    @Override public void getOutline(View v, Outline out) {
                        out.setRoundRect(0,0,v.getWidth(),v.getHeight(),dp(12));
                    }
                });
                iv.setClipToOutline(true);
                card.addView(iv,new LinearLayout.LayoutParams(-1,dp(124)));

                TextView cap=text(title,12.5f,TEXT,true);
                cap.setSingleLine(true);
                cap.setEllipsize(TextUtils.TruncateAt.END);
                cap.setPadding(dp(2),dp(7),dp(2),dp(3));
                card.addView(cap);

                LinearLayout meta=row();
                TextView fBadge=text(format,9.5f,ACCENT,true);
                fBadge.setBackground(pill(ACCENT_SOFT,6));
                fBadge.setPadding(dp(5),dp(1),dp(5),dp(1));
                meta.addView(fBadge);
                gap(meta,4);
                TextView aBadge=text(Picture.ASPECT_NAMES[asp],9.5f,MUTED,true);
                aBadge.setBackground(pill(TONAL,6));
                aBadge.setPadding(dp(5),dp(1),dp(5),dp(1));
                meta.addView(aBadge);
                meta.addView(new Space(this),new LinearLayout.LayoutParams(0,1,1));
                meta.addView(text(fmt.format(new Date(id)),9.5f,MUTED,false));
                card.addView(meta);

                LinearLayout.LayoutParams clp=new LinearLayout.LayoutParams(0,-2,1);
                if (col==0) clp.setMarginEnd(dp(5));
                else clp.setMarginStart(dp(5));
                pair.addView(card,clp);
            }
            LinearLayout.LayoutParams plp=new LinearLayout.LayoutParams(-1,-2);
            plp.bottomMargin=dp(10);
            historyList.addView(pair,plp);
        }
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
                recordHistory(movie,asGif?"GIF":"MP4");
                runOnUiThread(()->{
                    refreshHistory();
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
        final int w=Picture.GIF_W[aspectIndex], h=Picture.GIF_H[aspectIndex], fps=12;
        final int delayCs=Math.round(100f/fps); // ~80ms per frame
        final int stepSamples=Speech.RATE/fps;
        final int totalFrames=Math.max(1,(movie.samples()+stepSamples-1)/stepSamples);
        File file=File.createTempFile("clip",".gif",getCacheDir());
        Bitmap frameBmp=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(frameBmp);
        int[] pixels=new int[w*h];
        try {
            Picture exportPic=makePicture();
            canvas.scale(w/(float)exportPic.canvasW,h/(float)exportPic.canvasH);
            try (FileOutputStream fos=new FileOutputStream(file)) {
                GifEncoder gif=new GifEncoder(fos,w,h);
                for (int i=0;i<totalFrames;i++) {
                    if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                    exportPic.draw(canvas,movie,i*stepSamples);
                    frameBmp.getPixels(pixels,0,w,0,0,w,h);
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
                    .put(Math.round(b.scale*100)/100.0).put(b.flip)
                    .put(Math.round(b.fontScale*100)/100.0));
            }
        } catch (JSONException ignored) {}
        getPreferences(0).edit()
            .putString("draft",data.toString())
            .putInt("voice_style",voiceStyle)
            .putInt("aspect_index",aspectIndex)
            .putFloat("bg_scale",bgScale)
            .putFloat("bg_ox",bgOffsetX)
            .putFloat("bg_oy",bgOffsetY)
            .putFloat("char_x",charX)
            .putFloat("char_y",charY)
            .putFloat("char_scale",charScale)
            .putBoolean("char_flip",charFlip)
            .putBoolean("white_canvas",whiteCanvas)
            .putString("char_preset",charPreset)
            .apply();
    }
    void restore() {
        try {
            SharedPreferences sp=getPreferences(0);
            voiceStyle=Math.max(0,Math.min(Speech.STYLE_NAMES.length-1,sp.getInt("voice_style",Speech.STYLE_CUTE)));
            aspectIndex=Math.max(0,Math.min(Picture.ASPECT_NAMES.length-1,sp.getInt("aspect_index",0)));
            bgScale=Math.max(1f,Math.min(3f,sp.getFloat("bg_scale",1f)));
            bgOffsetX=sp.getFloat("bg_ox",0f);
            bgOffsetY=sp.getFloat("bg_oy",0f);
            charX=sp.getFloat("char_x",Picture.SIDE/2f);
            charY=sp.getFloat("char_y",390f);
            charScale=Math.max(0.3f,Math.min(2.4f,sp.getFloat("char_scale",1f)));
            charFlip=sp.getBoolean("char_flip",false);
            whiteCanvas=sp.getBoolean("white_canvas",false);
            charPreset=sp.getString("char_preset","");
            JSONArray data=new JSONArray(sp.getString("draft",""));
            for (int i=0;i<data.length();i++) {
                JSONArray a=data.getJSONArray(i);
                float sc=(float)a.optDouble(3,1.0);
                boolean fl=a.optBoolean(4,false);
                float fs=(float)a.optDouble(5,1.0);
                bubbles.add(new Speech.Bubble(a.getString(0),a.getInt(1),a.getInt(2),
                    Math.max(0.55f,Math.min(1.85f,sc)),fl,
                    Math.max(0.7f,Math.min(1.45f,fs))));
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
        static final int LAYER_BG=0, LAYER_CHAR=1, LAYER_BUBBLE=2, LAYER_BUBBLE_RESIZE=3;
        float offsetX,offsetY,lastX,lastY,startDist=1f,startScale=1f;
        boolean dragging,scaling;
        int activeLayer=LAYER_BG;
        int lastLayer=LAYER_BUBBLE;
        final ScaleGestureDetector pincher;
        final Paint handleFill=new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint handleStroke=new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint canvasBorder=new Paint(Paint.ANTI_ALIAS_FLAG);

        private float[] bubbleHandlePos(Speech.Bubble b) {
            return new float[]{b.x+92f*b.scale, b.y+72f*b.scale};
        }
        boolean hitBubbleHandle(float x, float y) {
            if (bubbles.isEmpty()) return false;
            float[] hp=bubbleHandlePos(bubbles.get(index));
            float dx=x-hp[0], dy=y-hp[1];
            return dx*dx+dy*dy <= 26f*26f;
        }
        boolean hitBubble(float x, float y, float pad) {
            if (bubbles.isEmpty()) return false;
            Speech.Bubble b=bubbles.get(index);
            return Math.abs(x-b.x)<102*b.scale*pad && Math.abs(y-b.y)<96*b.scale*pad;
        }
        int pickLayer(float x, float y, boolean forPinch) {
            if (!forPinch && hitBubbleHandle(x,y)) return LAYER_BUBBLE_RESIZE;
            if (hitBubble(x,y,forPinch?1.45f:1.0f)) return LAYER_BUBBLE;
            if (forPinch && !bubbles.isEmpty() && lastLayer==LAYER_BUBBLE && !picture.hitCharacter(x,y)) return LAYER_BUBBLE;
            if (picture.hitCharacter(x,y)) return LAYER_CHAR;
            return LAYER_BG;
        }
        void showScaleHint() {
            if (activeLayer==LAYER_BUBBLE || activeLayer==LAYER_BUBBLE_RESIZE) {
                if (!bubbles.isEmpty()) hint.setText("气泡 "+Math.round(bubbles.get(index).scale*100)+"%");
            } else if (activeLayer==LAYER_CHAR) {
                hint.setText("小猫 "+Math.round(charScale*100)+"%");
            } else {
                hint.setText("背景 "+Math.round(bgScale*100)+"%");
            }
        }
        Stage() {
            super(MainActivity.this);
            setContentDescription("小猫预览，可直接拖动或缩放气泡、小猫和背景");
            handleFill.setColor(ACCENT);
            handleStroke.setStyle(Paint.Style.STROKE);
            handleStroke.setColor(Color.WHITE);
            handleStroke.setStrokeWidth(3.2f);
            canvasBorder.setStyle(Paint.Style.STROKE);
            canvasBorder.setColor(0x22000000);
            canvasBorder.setStrokeWidth(2f);
            setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0,0,view.getWidth(),view.getHeight(),dp(16));
                }
            });
            setClipToOutline(true);
            pincher=new ScaleGestureDetector(MainActivity.this,new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override public boolean onScaleBegin(ScaleGestureDetector d) {
                    if (busy || player!=null) return false;
                    float fx=d.getFocusX()*picture.canvasW/getWidth(), fy=d.getFocusY()*picture.canvasH/getHeight();
                    activeLayer=pickLayer(fx,fy,true);
                    if (activeLayer==LAYER_BG && whiteCanvas && !bubbles.isEmpty()) activeLayer=LAYER_BUBBLE;
                    scaling=true; dragging=false;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                }
                @Override public boolean onScale(ScaleGestureDetector d) {
                    float raw=d.getScaleFactor();
                    if (Math.abs(raw-1f)<0.002f) return true;
                    float factor=Math.max(0.88f,Math.min(1.14f,raw));
                    if ((activeLayer==LAYER_BUBBLE || activeLayer==LAYER_BUBBLE_RESIZE) && !bubbles.isEmpty()) {
                        Speech.Bubble b=bubbles.get(index);
                        b.scale=Math.max(0.55f,Math.min(1.85f,b.scale*factor));
                    } else if (activeLayer==LAYER_CHAR && picture.character!=null) {
                        picture.setCharacterTransform(charX,charY,charScale*factor,charFlip);
                        charScale=picture.charScale;
                    } else if (!whiteCanvas) {
                        picture.setBackgroundTransform(bgScale*factor,bgOffsetX,bgOffsetY);
                        bgScale=picture.bgScale; bgOffsetX=picture.bgOffsetX; bgOffsetY=picture.bgOffsetY;
                    }
                    showScaleHint();
                    invalidate();
                    return true;
                }
                @Override public void onScaleEnd(ScaleGestureDetector d) {
                    scaling=false;
                    lastLayer=activeLayer==LAYER_BUBBLE_RESIZE?LAYER_BUBBLE:activeLayer;
                    getParent().requestDisallowInterceptTouchEvent(false);
                    resetHint();
                    remember();
                }
            });
        }
        @Override protected void onMeasure(int w,int h) {
            int maxW=MeasureSpec.getSize(w), maxH=MeasureSpec.getSize(h);
            float ratio=picture.canvasW/(float)Math.max(1,picture.canvasH);
            int mw=maxW, mh=Math.round(maxW/ratio);
            if (mh>maxH) {
                mh=maxH;
                mw=Math.round(maxH*ratio);
            }
            setMeasuredDimension(Math.max(1,mw),Math.max(1,mh));
        }
        @Override protected void onDraw(Canvas c) {
            c.save();
            c.scale(getWidth()/(float)picture.canvasW,getHeight()/(float)picture.canvasH);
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
                    // Preview-only subtle corner resize dot for effortless 1-finger scaling.
                    float[] hp=bubbleHandlePos(b);
                    float r=11f;
                    handleFill.setColor(ACCENT);
                    c.drawCircle(hp[0],hp[1],r,handleFill);
                    c.drawCircle(hp[0],hp[1],r,handleStroke);
                }
                if (whiteCanvas) c.drawRect(1,1,picture.canvasW-1,picture.canvasH-1,canvasBorder);
            }
            c.restore();
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            if(busy)return false;
            pincher.onTouchEvent(e);
            if (scaling) return true;
            float x=e.getX()*picture.canvasW/getWidth(),y=e.getY()*picture.canvasH/getHeight();
            switch(e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if(player!=null) {stop();return true;}
                    activeLayer=pickLayer(x,y,false);
                    if (activeLayer==LAYER_BUBBLE_RESIZE && !bubbles.isEmpty()) {
                        Speech.Bubble b=bubbles.get(index);
                        startDist=Math.max(24f,(float)Math.hypot(x-b.x,y-b.y));
                        startScale=b.scale;
                        showScaleHint();
                    } else if (activeLayer==LAYER_BUBBLE) {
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
                    getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (dragging && e.getPointerCount()==1) {
                        if (activeLayer==LAYER_BUBBLE_RESIZE && !bubbles.isEmpty()) {
                            Speech.Bubble b=bubbles.get(index);
                            float curDist=Math.max(12f,(float)Math.hypot(x-b.x,y-b.y));
                            b.scale=Math.max(0.55f,Math.min(1.85f,startScale*(curDist/startDist)));
                            showScaleHint();
                        } else if (activeLayer==LAYER_BUBBLE && !bubbles.isEmpty()) {
                            Speech.Bubble b=bubbles.get(index);
                            b.x=Math.max(70,Math.min(picture.canvasW-70,x-offsetX));
                            b.y=Math.max(54,Math.min(picture.canvasH-54,y-offsetY));
                        } else if (activeLayer==LAYER_CHAR && picture.character!=null) {
                            picture.setCharacterTransform(x-offsetX,y-offsetY,charScale,charFlip);
                            charX=picture.charX; charY=picture.charY;
                        } else if (!whiteCanvas) {
                            picture.setBackgroundTransform(bgScale,bgOffsetX+(x-lastX),bgOffsetY+(y-lastY));
                            bgOffsetX=picture.bgOffsetX; bgOffsetY=picture.bgOffsetY;
                            lastX=x; lastY=y;
                        }
                        invalidate();
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    dragging=false;
                    lastLayer=activeLayer==LAYER_BUBBLE_RESIZE?LAYER_BUBBLE:activeLayer;
                    getParent().requestDisallowInterceptTouchEvent(false);
                    resetHint();
                    remember(); break;
            }
            return true;
        }
    }
}
