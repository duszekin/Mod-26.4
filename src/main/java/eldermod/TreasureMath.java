package eldermod;

import java.util.List;
import java.util.Locale;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reading a treasure map's description, and working out a total the server does not send. */
final class TreasureMath {
    /** "351 / 4,479". The server puts a symbol from its own font where the slash is drawn. */
    private static final Pattern NUMBERS = Pattern.compile("^\\s*(\\d[\\d,]*)\\s*(?:/\\s*|\\s+)(\\d[\\d,]*)\\s*$");
    private static final Pattern PERCENT = Pattern.compile("(\\d{1,3})\\s*%");
    /** The characters the server draws the progress bar with. */
    static final String BARS = "\ua969\ua96b";

    /** part is 0 to 1, or -1 if the map says nothing. need is 0 when the map has no block count. */
    record Reading(double part, int done, int need) {}

    /** lines are the map's description as sent; bar is the fill read from the bar's colour, or -1. */
    static Reading read(List<String> lines, double bar, UnaryOperator<String> clean) {
        int done = 0, need = 0, percents = 0;
        double sum = 0;
        for (String raw : lines) {
            String text = clean.apply(raw.replaceAll("[\\uE000-\\uF8FF]+", " ")).toLowerCase(Locale.ROOT);
            Matcher numbers = NUMBERS.matcher(text);
            if (numbers.find()) {
                int have = number(numbers.group(1)), of = number(numbers.group(2));
                if (of >= 100 && have >= 0 && have <= of) {
                    done += have;
                    need += of;
                }
                continue;
            }
            // only the objective lines: rewards can have percentages in their names too
            if (!text.contains("mine") && raw.chars().noneMatch(c -> BARS.indexOf(c) >= 0)) continue;
            Matcher percent = PERCENT.matcher(text);
            if (percent.find()) {
                sum += Math.min(100, number(percent.group(1))) / 100.0;
                percents++;
            }
        }
        double part = percents > 0 ? sum / percents : -1;
        // the bar's colour is finer than the whole percent, as long as the two agree
        if (bar >= 0 && part >= 0 && Math.abs(bar - part) < 0.01) part = bar;
        if (need > 0) part = done / (double) need;
        return new Reading(part, done, need);
    }

    private static int number(String text) {
        try {
            return Integer.parseInt(text.replace(",", ""));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** Blocks mined against how far the bar moved, which gives the map's total. */
    static final class Estimate {
        double blocks, progress;
        private double last = -1;
        private long mined;
        /** The first step after starting is only part of a step, so it is not used. */
        private boolean whole;

        /** Forget where the last step was, for when blocks have been going to another map. */
        void pause() {
            last = -1;
        }

        void see(double part, long minedNow) {
            if (last < 0 || part < last) {
                last = part;
                mined = minedNow;
                whole = false;
                return;
            }
            if (part == last) return;
            double step = part - last;
            long dug = minedNow - mined;
            // big jumps are turbo, and long gaps are mining that did not count: neither says anything
            if (whole && dug > 0 && dug <= 200 && step <= 0.02) {
                blocks += dug;
                progress += step;
            }
            whole = true;
            last = part;
            mined = minedNow;
        }

        /** 0 until enough of the map has been seen. */
        int total() {
            return progress < 0.015 ? 0 : (int) Math.round(blocks / progress);
        }
    }
}
