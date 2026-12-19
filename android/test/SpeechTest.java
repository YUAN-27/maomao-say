package cc.puff.kitten;

import java.util.*;
import java.io.*;

public class SpeechTest {
    public static void main(String[] args) throws Exception {
        Speech s=new Speech(new FileInputStream("android/assets/reading.txt"),new FileInputStream("android/assets/voice.bin"));
        Speech.Movie m=s.prepare(Arrays.asList(new Speech.Bubble(Speech.EXAMPLE,180,97)));
        if (m.pages.size()!=4) throw new AssertionError();
        for (Speech.Page p:m.pages) {
            for (int i=0;i<p.marks.size();i++) {
                int at=p.marks.get(i);
                if (p.shown(at-1).length()!=i || p.shown(at).length()!=i+1) throw new AssertionError();
            }
            System.out.printf("%s %s %.3f-%.3f%n",p.text,s.readings(p.text),p.start/24000.,p.end/24000.);
        }
        try (OutputStream file=new FileOutputStream(".test-output/cat.pcm")) { file.write(m.pcm); }
        if (!s.readings("你好").equals(Arrays.asList("ni2","hao3"))) throw new AssertionError();
        Speech.Movie custom=s.prepare(Arrays.asList(new Speech.Bubble("你好呀！\n今天吃什么？",180,97),
                new Speech.Bubble("我想吃小鱼干。",300,120)));
        if (custom.pages.size()!=3 || Arrays.equals(custom.pcm,m.pcm)) throw new AssertionError();
        if (custom.at(custom.pages.get(1).end).bubble.x!=300) throw new AssertionError();
        if (Speech.split("十六个字以后会自动显示到下一页里面去").size()!=2) throw new AssertionError();
        System.out.println("PASS");
    }
}
