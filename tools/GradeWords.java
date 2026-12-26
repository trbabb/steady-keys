package dev.steady.keys.core;

import java.io.*;
import java.util.*;
import java.util.stream.IntStream;

/**
 * Word counts include plenty of typos. Keep a new word only if it turns up more often than people would
 * mistype something else that way, or run two words together. Takes the context model. Input lines are "base|new word cost", with costs in nats.
 */
public final class GradeWords {
    // People repeat the same misspellings, which the model of slipping fingers underrates.
    private static final float HABIT=1;
    // "Good morning" is a likelier phrase than "goodmorning" is a word. "Face book" isn't.
    private static final float JOINED=-.5f, ORDINARY=14;

    public static void main(String[] args) throws IOException {
        TapSearch words=new TapSearch();
        Map<String,Float> base=new HashMap<>();
        List<String> names=new ArrayList<>();
        List<Float> costs=new ArrayList<>();
        try (BufferedReader in=new BufferedReader(new InputStreamReader(System.in))) {
            for (String line;(line=in.readLine())!=null;) {
                String[] f=line.split(" ");
                float cost=Float.parseFloat(f[2]);
                if (f[0].equals("base")) {
                    words.add(f[1],1);
                    base.put(f[1],cost);
                } else {
                    names.add(f[1]);
                    costs.add(cost);
                }
            }
        }
        boolean[] keep=new boolean[names.size()];
        IntStream.range(0,keep.length).parallel().forEach(i -> {
            float cost=costs.get(i);
            keep[i]=true;
            for (var m:words.whole(names.get(i),null,0,TapProfile.GENERIC,Math.min(11,cost-5)))
                keep[i]&=base.get(m.word())+m.cost()-HABIT>cost;
        });
        WordModel model;
        try (InputStream in=new FileInputStream(args[0])) { model=new WordModel(in); }
        // Group by the first word, which is the slow part.
        Map<String,List<Integer>> splits=new TreeMap<>();
        for (int i=0;i<keep.length;i++) for (int at=1;keep[i] && at<names.get(i).length();at++) {
            String left=names.get(i).substring(0,at), right=names.get(i).substring(at);
            if (base.getOrDefault(left,99f)<ORDINARY && base.getOrDefault(right,99f)<ORDINARY && model.ids.containsKey(right))
                splits.computeIfAbsent(left,k -> new ArrayList<>()).add(i);
        }
        splits.forEach((left,all) -> {
            model.prepare(left+" ");
            for (int i:all) {
                float phrase=base.get(left)-model.logProbability(names.get(i).substring(left.length()));
                if (phrase-costs.get(i)<JOINED) keep[i]=false;
            }
        });
        for (int i=0;i<keep.length;i++) if (keep[i]) System.out.println(names.get(i));
    }
}
