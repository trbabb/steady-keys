package dev.steady.keys.core;

import dev.steady.keys.core.Board.Point;
import java.io.*;
import java.util.*;

/** One check per class of tap mistake, with the literal spellings that look like it. */
public final class TapInferenceTest {
    private static Decoder d;
    private static void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static Point[] centers(String keys) {
        Point[] p=new Point[keys.length()];
        for (int i=0;i<p.length;i++) {
            char c=keys.charAt(i);
            p[i]=c==' ' ? new Point(6,3.5f) : c=='.' ? new Point(8,3.5f) : c=='\'' ? null : Board.center(c);
        }
        return p;
    }
    /** Move one tap to a fraction of the way toward the center of the key that was meant. */
    private static Point[] toward(Point[] p,int i,Point meant,float part) {
        p[i]=new Point(p[i].x()+part*(meant.x()-p[i].x()),p[i].y()+part*(meant.y()-p[i].y()));
        return p;
    }
    private static void expect(String left,String keys,String result) {
        var r=d.rankTaps(keys,left,centers(keys),true);
        check(Objects.equals(result,r.correction(3)),left+"["+keys+"] expected "+result+" "+r);
    }

    public static void main(String[] args) throws Exception {
        String dir="app/src/main/assets/";
        d=new Decoder(new FileInputStream(dir+"en_context.wmlm"),new FileInputStream(dir+"english.txt"));

        // One word beats two words that happen to fit.
        expect("we can't leave ","wihtout","without");
        expect("i forgot to call ","themm","them");
        // A missing last letter is an edit, not a completion.
        expect("he already ","finishe","finished");
        expect("the food was ","fantasti","fantastic");
        check(d.rankTaps("becau","i left ").choices().get(0).equals("because"),"completions stay in the strip");

        // The next word settles an apostrophe.
        expect("","were leaving","we're leaving");
        expect("i think ","its raining","it's raining");
        expect("","lets eat","let's eat");
        for (String[] keep:new String[][]{{"","were you"},{"","its color"},{"she ","lets him"},{"they ","were leaving"},
                {"","well done"},{"i feel ","ill today"}}) expect(keep[0],keep[1],null);

        // The space can move by one letter or replace a letter.
        expect("she ","opene dthe","opened the");
        Point[] low=centers("ca  come");
        low[2]=new Point(6.9f,3.1f);
        check("can come".equals(d.rankTaps("ca  come","i hope you ",low).correction(3)),"n below its key");
        low=centers("the  at");
        for (String keep:List.of("the  dog","the  ants"))
            check(d.rankTaps(keep,"she fed ",centers(keep)).correction(3)==null,"a doubled space can be just that");
        low[4]=new Point(4.1f,3.1f);
        check("the cat".equals(d.rankTaps("the  at","she fed ",low).correction(3)),"c below its key");
        expect("the ","plan b",null);
        for (String s:List.of("in to","no one","a lot","any more")) expect("",s,null);
        // Even a centered Space can stand for a letter when the pieces make no sense.
        expect("","nor al","normal");
        expect("we were ","plannu g","planning");
        // Three words can run together.
        Point[] joined=centers("aboutnthenbeach");
        for (int i:new int[]{5,9}) joined[i]=new Point(6.9f,2.9f);
        check("about the beach".equals(d.rankTaps("aboutnthenbeach","i was thinking ",joined).correction(3)),"three words");

        // A period is directly below M.
        low=centers("itm");
        low[2]=new Point(8,2.9f);
        check("it.".equals(d.rankTaps("itm","please send ",low,true).correction(3)),"low M before a space");
        check("it".equals(d.rankTaps("itm","please send ",low,false).correction(3)),"no doubled period");
        low=centers("s.all");
        low[1]=new Point(8,3.1f);
        check("small".equals(d.rankTaps("s.all","he has a ",low).correction(3)),"M below its key");
        for (String s:List.of("team","from","hello.com","e.g","go.to")) expect("",s,null);

        // Two-letter words need strong context and a plausible touch.
        check("in".equals(d.rankTaps("jn","they live ",toward(centers("jn"),0,Board.center('i'),.4f)).correction(3)),"jn");
        // An abbreviation waits for the next word.
        Point[] pair=toward(centers("hr said"),1,Board.center('e'),.45f);
        check(d.rankTaps("hr","yesterday ",Arrays.copyOf(pair,2)).correction(3)==null,"hr alone");
        check("he said".equals(d.rankTaps("hr said","yesterday ",pair).correction(3)),"hr in context");
        for (String[] keep:new String[][]{{"talk to the ","hr"},{"it starts at six ","pm"},{"is it ","ok"},{"he is ","on"},{"","my"}})
            expect(keep[0],keep[1],null);

        // Real words only change near the edge of a key.
        Point[] edge=toward(centers("fawn"),0,Board.center('d'),.45f);
        check("dawn".equals(d.rankTaps("fawn","we woke up at ",edge).correction(3)),"edge");
        check(d.rankTaps("fawn","we woke up at ",edge).correction(2)==null,"Bold only");
        expect("we woke up at ","fawn",null);
        check(d.rankTaps("fawn","the deer and her ",edge).correction(3)==null,"context");

        // Several taps can miss in the same direction.
        Point[] shifted=centers("yjr");
        for (int i=0;i<3;i++) toward(shifted,i,Board.center("the".charAt(i)),.45f);
        check("the".equals(d.rankTaps("yjr","close ",shifted).correction(3)),"shifted hand");

        // Shorthand is neither a typo nor a suggestion.
        for (String s:List.of("lol","omg","idk","btw","wifi")) expect("",s,null);
        check(!d.rankTaps("wif","the ").choices().contains("wifi"),"never suggested");

        // Backspace inside a word keeps the rest of the run.
        check(type("we talked fot⌫r abiut an hour. ").equals("we talked for about an hour. "),"erase");
        check(type("a beautidk⌫ul day ").equals("a beautiful day "),"erase within a typo");
        // Erasing a space before punctuation keeps the correction. Space restores the literal taps.
        check(type("we met yestetday ⌫. ").equals("we met yesterday. "),"space then period");
        check(type("we met yestetday ⌫ ").equals("we met yestetday "),"keep literal");
        check(type("we met yestetday ⌫.⌫.").equals("we met yestetday."),"second undo is final");
        // A corrected word can still trade its space.
        check(type("they walke dthe dog ").equals("they walked the dog "),"moved space after a correction");

        // Space in the middle of a word leaves a fragment that gets corrected. The rest of the
        // word brings back the original taps. 
        String[][] torn={{"she was very exci ted ","she was very excited "},
                {"i want to rwmem ber ","i want to remember "},{"that is imprt ant ","that is important "},
                {"we saw yhe dog ","we saw the dog "},{"i like yhe red one ","i like the red one "}};
        for (String[] t:torn) check(type(t[0]).equals(t[1]),t[0]+"became "+type(t[0]));
        // The same with a thumb that drifts left. N is hit on the top edge of Space.
        String drift="were lka bing ";
        Point[] p=centers(drift);
        float[][] off={{-.25f,-.48f},{.35f,.22f},{-.09f,.37f},{.44f,-.5f},{.40f,.30f},{-.15f,.07f},{-.31f,.07f},{.46f,.24f}};
        for (int i=0;i<off.length;i++) p[i+5]=new Point(p[i+5].x()+off[i][0],p[i+5].y()+off[i][1]);
        check(type("were lka ",p).equals("we're okay "),"the fragment alone "+type("were lka ",p));
        check(type(drift,p).equals("we're planning "),"the whole word "+type(drift,p));
        check(type("were lka ⌫⌫",p).equals("were lk"),"undo still returns the taps "+type("were lka ⌫⌫",p));

        // Contractions sit after the noise in the model's vocabulary, but they are ordinary words.
        for (String[] c:new String[][]{{"i ","didnt","didn't"},{"i ","wasnt","wasn't"},{"they ","werent","weren't"},{"it ","doesnt","doesn't"},
                {"i ","csnt","can't"},{"she ","womt","won't"},{"","woukdnt","wouldn't"},{"that ","foesnt","doesn't"},{"they ","weren","weren't"}})
            expect(c[0],c[1],c[2]);
        for (String s:List.of("don't","can't","weren't","won't")) expect("they ",s,null);
        check(d.rankTaps("wo","it ").choices().contains("won't"),"completes won't "+d.rankTaps("wo","it "));
        for (String s:List.of("dont","didnt","wont","cant","can't"))
            check(Collections.disjoint(d.rankTaps(s,"i ").choices(),List.of("dont","didnt","wont","cant")),"bare form offered for "+s);

        // A closing quote or bracket finishes a word too.
        check(type("the word \"consxiousness\" ").equals("the word \"consciousness\" "),"closing quote "+type("the word \"consxiousness\" "));
        check(type("he left (yestetday) ").equals("he left (yesterday) "),"closing bracket");
        // So does the second half of a compound, unless it is very short.
        check(type("a self-reflextion ").equals("a self-reflection "),"compound "+type("a self-reflextion "));
        for (String s:List.of("a sci-fi ","run it -vf ","a co-op ")) check(type(s).equals(s),"left alone "+type(s));
        // Undo keeps the taps, until more letters make another word.
        check(type("his stuggle ⌫s ").equals("his struggles "),"grew after undo "+type("his stuggle ⌫s "));
        check(type("we met yestetday ⌫x⌫ ").equals("we met yestetday "),"still literal");
        check(type("it is cutr ⌫\n").equals("it is cute\n"),"new line after undo "+type("it is cutr ⌫\n"));

        // A short stroke right after a letter. Taps skid in the middle of a word, but "we" is this short too.
        Swipe toE=stroke(new Point(1.6f,.5f),new Point(2.75f,.55f)), offI=stroke(new Point(7.5f,.5f),new Point(8.3f,1.1f));
        for (String[] w:new String[][]{{"when","i will tell you "},{"think","i "},{"can",""},{"if","ask "}})
            check(d.startsWord(w[0],"w",w[1],toE),w[1]+w[0]+" + we");
        for (String[] t:new String[][]{{"s","w","that is "},{"t","w","we have "},{"kno","w","i "},{"vie","w","a great "},{"ans","w","what is the "}})
            check(!d.startsWord(t[0],t[1],t[2],toE),t[0]+"|"+t[1]);
        for (String[] t:new String[][]{{"we","in the "},{"th","this is the "},{"servat","self "},{"th","some "}})
            check(!d.startsWord(t[0],"i",t[1],offI),t[0]+"|i");

        // Words the context model has never seen, from the graded list and the supplement.
        expect("i am a ","homuncukus","homunculus");
        expect("that takes ","meracognition","metacognition");
        check(d.rankTaps("trafeoff","it was a ").choices().get(0).equals("tradeoff"),"offered first");
        // Names, brands and slang that people type all the time, but not their usual misspellings.
        for (String[] w:new String[][]{{"please ","venmo"},{"we went to ","ikea"},{"import ","numpy"},{"the ","iphone"}})
            check(d.rankTaps(w[1],w[0]).minimumLevel()>3,w[1]+" stands");
        for (String[] w:new String[][]{{"i will ","definately","definitely"},{"on a ","seperate","separate"},{"did you ","recieve","receive"}})
            expect(w[0],w[1],w[2]);
        // A misspelling that turns up in real text is still a misspelling.
        for (String[] w:new String[][]{{"i will ","definatly","definitely"},{"i was so ","dissapointed","disappointed"},{"see you ","tommorow","tomorrow"}})
            expect(w[0],w[1],w[2]);
        // One ordinary word for another. Both the tap and the sentence have to lean that way, unless Bold is on.
        Point[] thus=toward(centers("thus"),2,Board.center('i'),.4f);
        check("this".equals(d.rankTaps("thus","what else is like ",thus).correction(4)),"Bold fits the sentence");
        check(d.rankTaps("thus","what else is like ",thus).correction(3)==null,"Balanced keeps a real word");
        for (String[] w:new String[][]{{"","its"},{"","lets"},{"he picked up ","its"}})
            check(d.rankTaps(w[1],w[0]).correction(4)==null,"Bold leaves the apostrophe out of "+w[1]);
        check(d.rankTaps("feng shui","the ").correction(4)==null,"two words stay apart");
        check(d.rankTaps("thus","what else is like ",centers("thus")).correction(4)==null,"a centered tap is meant");
        // Commonness never outranks a word that fits, and an obscure word is no reason to keep a typo.
        expect("please send me the ","recwipt","receipt");
        expect("he left the ","chais","chairs");
        for (String[] w:new String[][]{{"she sat on the ","chaur","chair"},{"we ate ","dinnwr","dinner"},{"turn left at the ","cornwr","corner"}})
            expect(w[0],w[1],w[2]);

        // A word typed in front of another one is still a fresh word.
        TapRun front=new TapRun();
        String before="run a ", after="farm";
        for (char c:"smsll".toCharArray()) {
            var from=new EditorContext(before+after,0,before.length(),before.length());
            before+=c;
            front.tapped(from,new EditorContext(before+after,0,before.length(),before.length()),""+c);
        }
        check(front.word(new EditorContext(before+after,0,before.length(),before.length())).value().equals("smsll"),"typed in front");
        TapRun inside=new TapRun();
        inside.tapped(new EditorContext("fam",0,2,2),new EditorContext("farm",0,3,3),"r");
        check(!inside.active(),"typed inside");

        // Unapplied or foreign edits end the run.
        TapRun run=new TapRun();
        EditorContext a=at("te"), b=at("tes");
        run.tapped(at(""),at("t"),"t");
        run.tapped(at("t"),a,"e");
        run.tapped(a,b,"s");
        run.deleted(b);
        check(run.active(),"waiting for the editor");
        run.verify(at("te"));
        check(run.word(at("te")).value().equals("te"),"applied");
        run.deleted(at("te"));
        run.verify(at("te"));
        check(run.word(at("te"))==null,"not applied");
        System.out.println("Passed boundary, apostrophe, period, short-word, edge, backspace and undo classes");
    }

    private static Swipe stroke(Point a,Point b) {
        var path=new Swipe.Builder();
        for (int i=0;i<=8;i++) path.add(new Crossing.Sample(a.x()+(b.x()-a.x())*i/8,a.y()+(b.y()-a.y())*i/8,14*i));
        return path.finish();
    }

    private static EditorContext at(String s) { return new EditorContext(s,0,s.length(),s.length()); }

    /** The same steps as the keyboard, one tap at a time. */
    private static String type(String keys) { return type(keys,null); }
    private static String type(String keys,Point[] touches) {
        String text="";
        TapRun run=new TapRun();
        for (int i=0;i<keys.length();i++) {
            char c=keys.charAt(i);
            var here=at(text);
            String k=String.valueOf(c);
            if (c=='⌫') {
                var undo=run.undo(here);
                if (undo!=null) {
                    text=text.substring(0,undo.from())+undo.value();
                    run.undone(at(text));
                } else {
                    run.deleted(here);
                    text=text.substring(0,text.length()-1);
                }
                continue;
            }
            Point p=touches!=null ? touches[i] : c==' ' ? new Point(6,3.5f) : c=='.' ? new Point(8,3.5f) : c>='a' && c<='z' ? Board.center(c) : null;
            var again=run.again(here,k);
            if (again!=null) {
                text=text.substring(0,again.word().from())+again.result()+k;
                run.corrected(at(text),again.word().value(),again.result()+k,p);
                continue;
            }
            if (c==' ' || TapRun.CLOSERS.indexOf(c)>=0) {
                var tail=run.word(here);
                var pair=run.pair(here);
                var decision=TapRun.decide(d,here,tail,pair,3,run.touches(tail,pair),c==' ');
                if (decision.candidate()!=null) {
                    text=text.substring(0,decision.word().from())+decision.candidate()+k;
                    run.corrected(at(text),decision.word().value(),decision.candidate()+k,p);
                    continue;
                }
            }
            text+=k;
            if (Character.isLetter(c) || " .'".indexOf(c)>=0) run.tapped(here,at(text),k,p);
            else run.clear();
        }
        return text;
    }
}
