package eldermod;

/** Every word shown by the mod starts with a capital letter. */
final class Text {
    static String title(String text) {
        StringBuilder out = new StringBuilder(text.length());
        boolean start = true, command = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == ' ') {
                start = true;
                command = false;
            } else if (start && (c == '/' || c == '!')) {
                command = true;
                start = false;
            } else if (Character.isLetter(c)) {
                if (start && !command) c = Character.toUpperCase(c);
                start = false;
            } else if (Character.isDigit(c)) {
                start = false;
            } else if (c == '-' && !command) {
                start = true;
            }
            out.append(c);
        }
        return out.toString();
    }
}
