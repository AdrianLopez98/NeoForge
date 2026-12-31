package forge.neo.stats;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.time.format.TextStyle;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import forge.neo.NeoLanguage;
import forge.util.CardTranslation;

/**
 * How what is recorded is told in the language of the interface. The history keeps the English name of each card
 * (it is the key everything is counted by), so it is translated here and only when it is shown. Shared with Android.
 */
public final class StatsText {

    private static final Pattern NUMBERED = Pattern.compile("^(#\\d+ )(.*)$", Pattern.DOTALL);

    private StatsText() {
    }

    public static Locale locale() {
        try {
            return Locale.forLanguageTag(NeoLanguage.current());
        } catch (final RuntimeException e) {
            return Locale.ENGLISH;
        }
    }

    /** A card by its English name; whatever is not a card comes back as it is. */
    public static String card(final String english) {
        if (english == null) {
            return "?";
        }
        final String said = CardTranslation.getTranslatedName(english);
        return said == null || said.trim().isEmpty() ? english : said;
    }

    /** What {@link GameLog#label} says: "#2 Kraum + Tymna", each commander on its own, or the name of a player. */
    public static String who(final String label) {
        if (label == null) {
            return "?";
        }
        final Matcher m = NUMBERED.matcher(label);
        final String number = m.matches() ? m.group(1) : "";
        final StringBuilder out = new StringBuilder();
        for (final String one : label.substring(number.length()).split(" \\+ ")) {
            out.append(out.length() == 0 ? "" : " + ").append(card(one));
        }
        return number + out;
    }

    /** "30 dic 2026". */
    public static String day(final LocalDate day) {
        return day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale()));
    }

    public static String day(final long millis) {
        return day(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate());
    }

    /** "30 dic 2026, 21:05". */
    public static String when(final long millis) {
        return DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(locale())
                .format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()));
    }

    /** 0 is Monday. */
    public static String weekday(final int day, final boolean whole) {
        return java.time.DayOfWeek.of(day + 1).getDisplayName(whole ? TextStyle.FULL_STANDALONE
                : TextStyle.SHORT_STANDALONE, locale());
    }

    public static String month(final LocalDate day) {
        return day.getMonth().getDisplayName(TextStyle.SHORT_STANDALONE, locale());
    }

    public static String number(final long n) {
        return String.format(locale(), "%,d", n);
    }

    public static String decimal(final double v) {
        return String.format(locale(), "%.1f", v);
    }
}
