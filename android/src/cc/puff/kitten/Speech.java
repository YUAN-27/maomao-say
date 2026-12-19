package cc.puff.kitten;

import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;

/** Schedule recorded, tone-specific Mandarin units. All timing uses mono PCM sample indices. */
final class Speech {
    static final int RATE = 24000;
    static final int STYLE_CUTE = 0, STYLE_BABY = 1, STYLE_LOW = 2, STYLE_DOOMER = 3;
    static final String[] STYLE_NAMES = {"软萌小猫", "奶音更重", "呆萌低音", "俄系 Doomer"};
    static final float[] STYLE_PITCH = {1.00f, 1.15f, 0.84f, 1.00f};
    static final int[] STYLE_GAP = {26, 20, 34, 38};
    static final String EXAMPLE = "就是我发现\n把自己夹在枕头和被子中间\n再闭上眼睛\n会很酥胡";

    static final class Bubble {
        String text;
        float x, y;
        float scale = 1f;
        boolean flip = false;
        float fontScale = 1f;
        Bubble(String text, float x, float y) { this(text, x, y, 1f, false, 1f); }
        Bubble(String text, float x, float y, float scale, boolean flip) {
            this(text, x, y, scale, flip, 1f);
        }
        Bubble(String text, float x, float y, float scale, boolean flip, float fontScale) {
            this.text=text; this.x=x; this.y=y; this.scale=scale; this.flip=flip; this.fontScale=fontScale;
        }
        Bubble copy() { return new Bubble(text, x, y, scale, flip, fontScale); }
    }
    static final class Page {
        final Bubble bubble;
        final int start;
        int end;
        String text = "";
        final List<Integer> marks = new ArrayList<>();
        Page(Bubble b, int start) { this.bubble=b; this.start=start; }
        String shown(int sample) {
            int i=0;
            while (i<marks.size() && marks.get(i)<=sample) i++;
            return text.substring(0, text.offsetByCodePoints(0,i));
        }
    }
    static final class Movie {
        final List<Page> pages = new ArrayList<>();
        byte[] pcm;
        int samples() { return pcm.length/2; }
        Page at(int sample) {
            for (Page page:pages) if (sample<page.end) return page;
            return pages.get(pages.size()-1);
        }
    }

    private final Map<String, String> dict = new HashMap<>();
    private final Map<String, byte[]> units = new HashMap<>();
    private final Map<String, byte[]> unitsDoomer = new HashMap<>();
    Speech(InputStream dictionary, InputStream bank) throws IOException {
        this(dictionary, bank, null);
    }
    Speech(InputStream dictionary, InputStream bank, InputStream doomerBank) throws IOException {
        try (BufferedReader in = new BufferedReader(new InputStreamReader(dictionary, StandardCharsets.UTF_8))) {
            String row;
            while ((row=in.readLine())!=null) {
                int pos=row.indexOf(' ');
                dict.put(row.substring(0,pos),row.substring(pos+1));
            }
        }
        // Common colloquial readings and the supplied example.
        dict.put("夹在","jia1 zai4");
        dict.put("眼睛","yan3 jing0");
        dict.put("舒服","shu1 fu0");
        dict.put("自己","zi4 ji3");
        loadBank(bank, units);
        if (doomerBank!=null) loadBank(doomerBank, unitsDoomer);
    }
    private static void loadBank(InputStream bank, Map<String, byte[]> target) throws IOException {
        try (DataInputStream in=new DataInputStream(new BufferedInputStream(bank))) {
            while (true) {
                String name;
                try { name=in.readUTF(); } catch (EOFException done) { break; }
                byte[] data=new byte[in.readInt()];
                in.readFully(data);
                target.put(name,data);
            }
        }
    }

    private static final String[] INITIALS = {
        "zh","ch","sh","b","p","m","f","d","t","n","l","g","k","h","j","q","x","r","z","c","s","y","w"
    };
    private static final Map<String, String> ROW_MAP = new HashMap<>();
    private static final Map<String, String> CV_FIX = new HashMap<>();
    static {
        ROW_MAP.put("b","b"); ROW_MAP.put("p","p"); ROW_MAP.put("m","m"); ROW_MAP.put("f","h");
        ROW_MAP.put("d","d"); ROW_MAP.put("t","t"); ROW_MAP.put("n","n"); ROW_MAP.put("l","l");
        ROW_MAP.put("g","g"); ROW_MAP.put("k","k"); ROW_MAP.put("h","h");
        ROW_MAP.put("j","j"); ROW_MAP.put("q","q"); ROW_MAP.put("x","x");
        ROW_MAP.put("zh","j"); ROW_MAP.put("ch","c"); ROW_MAP.put("sh","s"); ROW_MAP.put("r","l");
        ROW_MAP.put("z","z"); ROW_MAP.put("c","c"); ROW_MAP.put("s","s");
        ROW_MAP.put("y","y"); ROW_MAP.put("w","w"); ROW_MAP.put("","");

        String[] pairs = {
            "ba","ba","bi","bi","bu","bu","bo","bo","be","bei",
            "pa","pa","pi","pi","pu","pu","po","po","pe","pei",
            "ma","ma","mi","mi","mu","mu","mo","mo","me","mei",
            "da","da","di","di","du","du","do","dou","de","de",
            "ta","ta","ti","ti","tu","tu","to","tou","te","te",
            "na","na","ni","ni","nu","nu","no","nou","ne","ne",
            "la","la","li","li","lu","lu","lo","lou","le","le",
            "ga","ga","gi","ji","gu","gu","go","gou","ge","ge",
            "ka","ka","ki","qi","ku","ku","ko","kou","ke","ke",
            "ha","ha","hi","xi","hu","hu","ho","hou","he","he",
            "ja","jia","ji","ji","ju","ju","jo","jiu","je","jie",
            "qa","qia","qi","qi","qu","qu","qo","qiu","qe","qie",
            "xa","xia","xi","xi","xu","xu","xo","xiu","xe","xie",
            "za","za","zi","ji","zu","zu","zo","zou","ze","ze",
            "ca","ca","ci","qi","cu","cu","co","cou","ce","ce",
            "sa","sa","si","xi","su","su","so","sou","se","se",
            "ya","ya","yi","yi","yu","yu","yo","you","ye","ye",
            "wa","wa","wi","yi","wu","wu","wo","wo","we","wei",
            "a","a","i","yi","u","wu","o","wo","e","e"
        };
        for (int i=0;i<pairs.length;i+=2) CV_FIX.put(pairs[i],pairs[i+1]);
    }

    /** Simplify a toned pinyin syllable to a fuzzy kana-like open CV unit while preserving tone. */
    static String toKanaCv(String key) {
        if (key.length()<2) return key;
        char tone=key.charAt(key.length()-1);
        String base=key.substring(0,key.length()-1);
        if (base.equals("m") || base.equals("n") || base.equals("ng") || base.equals("hm") || base.equals("hng"))
            return "en"+tone;
        String ini="", fin=base;
        for (String cand:INITIALS) {
            if (base.startsWith(cand)) { ini=cand; fin=base.substring(cand.length()); break; }
        }
        String row=ROW_MAP.getOrDefault(ini,"");
        String vowel;
        if (fin.equals("i") && (ini.equals("zh") || ini.equals("ch") || ini.equals("sh") || ini.equals("r") || ini.equals("z") || ini.equals("c") || ini.equals("s"))) {
            vowel="u";
        } else if (fin.equals("iu") || fin.equals("iou")) {
            vowel="u";
        } else if (fin.equals("ui") || fin.equals("uei")) {
            vowel="e";
        } else {
            String core=fin;
            if (core.length()>1 && (core.charAt(0)=='i' || core.charAt(0)=='u' || core.charAt(0)=='v')) core=core.substring(1);
            if (core.endsWith("ng")) core=core.substring(0,core.length()-2);
            else if (core.endsWith("n")) core=core.substring(0,core.length()-1);
            if (core.isEmpty() && !fin.isEmpty()) core=fin.substring(0,1);
            if (core.startsWith("a")) vowel="a";
            else if (core.startsWith("o")) vowel="o";
            else if (core.startsWith("e")) vowel="e";
            else if (core.startsWith("u") || core.startsWith("v")) vowel="u";
            else vowel="i";
        }
        String cv=CV_FIX.getOrDefault(row+vowel, CV_FIX.getOrDefault(vowel,"a"));
        return cv+tone;
    }

    static List<String> split(String text) {
        List<String> result=new ArrayList<>();
        StringBuilder part=new StringBuilder();
        for (int cp:text.codePoints().toArray()) {
            boolean line=cp=='\n';
            if (!line) part.appendCodePoint(cp);
            if (line || "。！？；!?;…".indexOf(cp)>=0 || part.codePointCount(0,part.length())>=16) {
                if (!part.toString().trim().isEmpty()) result.add(part.toString().trim());
                part.setLength(0);
            }
        }
        if (!part.toString().trim().isEmpty()) result.add(part.toString().trim());
        return result;
    }

    private static final String[] LATIN = ("ei1 bi4 xi1 di4 yi1 ai4 ji1 ei4 ai4 jie1 kai1 ai2 mu3 en1 ou1 pi1 " +
        "qiu1 er2 ai1 ti1 you1 wei1 wu1 ai1 wai1 zi1").split(" ");

    List<String> readings(String text) {
        List<String> out=new ArrayList<>();
        for (int i=0;i<text.length();) {
            int cp=text.codePointAt(i);
            int n=Character.charCount(cp);
            String value=null;
            for (int j=Math.min(text.length(),i+5);j>i;j--) {
                value=dict.get(text.substring(i,j));
                if (value!=null) { n=j-i; break; }
            }
            if (cp>='0' && cp<='9') value=dict.get("零一二三四五六七八九".substring(cp-'0',cp-'0'+1));
            int lower=Character.toLowerCase(cp);
            if (lower>='a' && lower<='z') value=LATIN[lower-'a'];
            if (value==null) value=Character.isLetterOrDigit(cp)?"en1":"-";
            Collections.addAll(out,value.split(" "));
            i+=n;
        }
        // Mandarin third-tone sandhi and the context-dependent tones of 一 / 不.
        for (int i=0;i+1<out.size();i++) {
            String cur=out.get(i), next=out.get(i+1);
            if (cur.endsWith("3") && next.endsWith("3")) out.set(i,cur.substring(0,cur.length()-1)+"2");
            if (cur.equals("bu4") && next.endsWith("4")) out.set(i,"bu2");
            if (cur.equals("yi1") && next.matches(".*[1234]") && text.codePointAt(text.offsetByCodePoints(0,i))=='一')
                out.set(i,next.endsWith("4")?"yi2":"yi4");
        }
        return out;
    }

    private byte[] sound(String key, int style) {
        Map<String, byte[]> bank=(style==STYLE_DOOMER && !unitsDoomer.isEmpty()) ? unitsDoomer : units;
        String mapped=toKanaCv(key);
        if (bank.containsKey(mapped)) return bank.get(mapped);
        String stem=mapped.substring(0,mapped.length()-1);
        for (int t:new int[]{1,2,4,3}) if (bank.containsKey(stem+t)) return bank.get(stem+t);
        char tone=key.charAt(key.length()-1);
        if (bank.containsKey("a"+tone)) return bank.get("a"+tone);
        return bank.get("a1");
    }

    private static void rest(ByteArrayOutputStream audio,int ms) {
        if (ms<=0) return;
        audio.write(new byte[ms*RATE/500],0,ms*RATE/500);
    }

    /** Lightweight linear-interpolated resampling + gain with soft clamp for prosody and voice styles. */
    private static byte[] renderClip(byte[] raw, float rate, float gain) {
        if (Math.abs(rate-1f)<0.002f && Math.abs(gain-1f)<0.002f) return raw;
        int inSamples=raw.length/2;
        int outSamples=Math.max(1,Math.round(inSamples/rate));
        byte[] out=new byte[outSamples*2];
        for (int i=0;i<outSamples;i++) {
            float pos=i*rate;
            int idx=(int)pos;
            if (idx>=inSamples) break;
            int s0=(short)((raw[idx*2]&0xff)|(raw[idx*2+1]<<8));
            int s1=idx+1<inSamples ? (short)((raw[idx*2+2]&0xff)|(raw[idx*2+3]<<8)) : s0;
            float frac=pos-idx;
            float val=(s0+frac*(s1-s0))*gain;
            if (val>32767f) val=32767f;
            else if (val<-32767f) val=-32767f;
            int sample=Math.round(val);
            out[i*2]=(byte)(sample&0xff);
            out[i*2+1]=(byte)((sample>>8)&0xff);
        }
        return out;
    }

    Movie prepare(List<Bubble> bubbles) {
        return prepare(bubbles, STYLE_CUTE);
    }

    Movie prepare(List<Bubble> bubbles, int style) {
        int sIdx=Math.max(0,Math.min(STYLE_NAMES.length-1,style));
        float basePitch=STYLE_PITCH[sIdx];
        int baseGap=STYLE_GAP[sIdx];
        Movie movie=new Movie();
        ByteArrayOutputStream audio=new ByteArrayOutputStream();
        for (Bubble b:bubbles) for (String text:split(b.text)) {
            Page page=new Page(b.copy(),audio.size()/2);
            movie.pages.add(page);
            page.text=text;
            int[] chars=text.codePoints().toArray();
            List<String> syllables=readings(text);
            // Collect voiced indices so sentence-final intonation bends the last 1-3 spoken syllables.
            List<Integer> voicedIndices=new ArrayList<>();
            for (int i=0;i<chars.length;i++) if (!syllables.get(i).equals("-")) voicedIndices.add(i);
            int tailEnd=0; // 1=question, 2=exclaim, 3=ellipsis
            if (text.endsWith("？") || text.endsWith("?")) tailEnd=1;
            else if (text.endsWith("！") || text.endsWith("!")) tailEnd=2;
            else if (text.endsWith("…") || text.endsWith("...")) tailEnd=3;
            int voicedTotal=voicedIndices.size();
            int voicedSeen=0;
            Random rng=new Random(text.hashCode()*31L+sIdx);

            rest(audio,65);
            for (int i=0;i<chars.length;i++) {
                page.marks.add(audio.size()/2);
                String key=syllables.get(i);
                if (key.equals("-")) {
                    rest(audio,Character.isWhitespace(chars[i])?45:"，、：,:".indexOf(chars[i])>=0?200:85);
                    continue;
                }
                int fromEnd=voicedTotal-voicedSeen; // 1 for last voiced syllable
                voicedSeen++;
                float pitch=basePitch*(0.975f+rng.nextFloat()*0.05f);
                float gain=0.93f+rng.nextFloat()*0.11f;
                if (sIdx==STYLE_DOOMER) {
                    // Deadpan melancholic Russian Doomer prosody: flat slight downward droop.
                    pitch=basePitch*(0.99f+rng.nextFloat()*0.02f);
                    pitch*=1.015f-0.055f*(voicedSeen/(float)Math.max(1,voicedTotal));
                    if (tailEnd==1 && fromEnd<=2) pitch*=1.045f; // understated dry question
                    else if (tailEnd==3 && fromEnd<=2) { pitch*=0.94f; gain*=0.85f; }
                } else {
                    if (tailEnd==1 && fromEnd<=3) {
                        float share=(4-fromEnd)/3f; // 0.33, 0.67, 1.0
                        pitch*=1f+0.13f*share;
                    } else if (tailEnd==2 && fromEnd<=2) {
                        float share=(3-fromEnd)/2f;
                        pitch*=1f+0.06f*share;
                        gain*=1.08f;
                    } else if (tailEnd==3 && fromEnd<=2) {
                        float share=(3-fromEnd)/2f;
                        pitch*=1f-0.08f*share;
                        gain*=0.84f;
                    }
                    // Slight natural declination across longer lines.
                    if (voicedTotal>=6 && tailEnd!=1) {
                        pitch*=1.02f-0.04f*(voicedSeen/(float)voicedTotal);
                    }
                }
                byte[] clip=renderClip(sound(key,sIdx),pitch,gain);
                audio.write(clip,0,clip.length);
                int gap=key.endsWith("0")?0:Math.max(0,baseGap+rng.nextInt(9)-4);
                rest(audio,gap);
            }
            int elapsed=(audio.size()/2-page.start)*1000/RATE;
            int minimum=chars.length<6 ? 1190+70*chars.length : 1540+94*(chars.length-5);
            rest(audio,Math.max(410,minimum-elapsed));
            page.end=audio.size()/2;
            if (page.end>RATE*60) throw new IllegalArgumentException("台词超过 60 秒，请分成两次导出");
        }
        if (movie.pages.isEmpty()) throw new IllegalArgumentException("先写一句台词吧");
        movie.pcm=audio.toByteArray();
        return movie;
    }
}
