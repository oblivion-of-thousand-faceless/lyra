package app.lyra.kabinet.homework;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * A homework draft → separate items. One line = one item; numbering and bullets
 * are stripped; empty lines and duplicates are dropped. A solid paragraph with no line breaks is
 * a single item: splitting it on full stops is dangerous ("Sleep at 23:00. No phone." is one item).
 */
public final class DraftSplitter {
    private static final Pattern ITEM_PREFIX = Pattern.compile(
            "^\\s*(?:[-•*–]|\\d+[.)]|[a-zа-яіїє][.)])\\s+", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private DraftSplitter() {}

    public static List<String> split(String draft) {
        var items = new ArrayList<String>();
        if (draft == null) return items;
        for (String line : draft.split("\\R")) {
            String text = ITEM_PREFIX.matcher(line).replaceFirst("").strip();
            if (!text.isEmpty() && !items.contains(text)) items.add(text);
        }
        return items;
    }
}
