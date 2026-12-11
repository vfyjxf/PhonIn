package dev.vfyjxf.phonin;

/**
 * How tones are encoded in a phonetic system's normalized readings.
 */
public enum ToneConvention {
    /**
     * No tone markers in normalized readings (e.g. Japanese romaji, Korean Hangul).
     */
    NONE {
        @Override
        public String strip(String normalized) {
            return normalized;
        }
    },
    /**
     * Trailing ASCII digit 0-9 encodes the tone (e.g. Mandarin {@code zhong1}, Cantonese {@code
     * zung1}).
     */
    DIGIT {
        @Override
        public String strip(String normalized) {
            int len = normalized.length();
            if (len > 0) {
                char last = normalized.charAt(len - 1);
                if (last >= '0' && last <= '9') {
                    return normalized.substring(0, len - 1);
                }
            }
            return normalized;
        }
    },
    /**
     * Bopomofo tone marks (ˊ ˇ ˋ ˙) at start or end of a Zhuyin reading.
     */
    ZHUYIN {
        @Override
        public String strip(String normalized) {
            int start = 0;
            int end = normalized.length();
            while (start < end && isZhuyinTone(normalized.charAt(start))) {
                start++;
            }
            while (end > start && isZhuyinTone(normalized.charAt(end - 1))) {
                end--;
            }
            return (start == 0 && end == normalized.length())
                    ? normalized
                    : normalized.substring(start, end);
        }

        private boolean isZhuyinTone(char c) {
            return c == '\u02CA' // ˊ second tone
                    || c == '\u02C7' // ˇ third tone
                    || c == '\u02CB' // ˋ fourth tone
                    || c == '\u02D9'; // ˙ neutral tone
        }
    };

    /**
     * Strip tone markers from a normalized reading, returning its toneless syllable.
     */
    public abstract String strip(String normalized);
}
