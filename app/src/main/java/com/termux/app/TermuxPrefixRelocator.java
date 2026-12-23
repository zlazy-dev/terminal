package com.termux.app;

import com.termux.shared.termux.TermuxConstants;

import java.nio.charset.Charset;
import java.util.regex.Pattern;

/**
 * Relocates files of packages compiled for the {@code com.termux} app package so that they work under
 * {@link TermuxConstants#TERMUX_PACKAGE_NAME}, without having to recompile them.
 * <p/>
 * Termux packages have paths like {@code /data/data/com.termux/files/usr} hardcoded.
 * <p/>
 * - In text files (scripts, configs, dpkg database) they are replaced with the real path.
 * <p/>
 * - In binary files the length of a string cannot change, so each path is replaced with an alias of
 * exactly the same length, that is a symlink in the app data directory. For example the 31 characters
 * {@code /data/data/com.termux/files/usr} become {@code /data/data/com.zlazy.terminal/u}, where
 * {@code u} is a symlink to {@code files/usr}. This depends on the length of the package name, so if
 * it is changed again, then {@link #ALIASES} must be updated too. TermuxPrefixRelocatorTest checks it.
 * <p/>
 * The bare {@code /data/data/com.termux/files} is too short for an alias and is not replaced in
 * binaries. It is used by termux-exec only as a fallback for the {@code TERMUX__ROOTFS} environment
 * variable, which is exported by {@link com.termux.shared.termux.shell.command.environment.TermuxShellEnvironment}.
 */
final class TermuxPrefixRelocator {

    /** The package name for which the packages have been compiled. */
    private static final String SOURCE_PACKAGE_NAME = "com.termux";
    private static final String SOURCE_DATA_DIR_PATH = "/data/data/" + SOURCE_PACKAGE_NAME;

    private static final String TARGET_PACKAGE_NAME = TermuxConstants.TERMUX_PACKAGE_NAME;
    private static final String TARGET_DATA_DIR_PATH = TermuxConstants.TERMUX_INTERNAL_PRIVATE_APP_DATA_DIR_PATH;

    /** Bytes are mapped 1:1 to chars, so any content survives a round trip. */
    private static final Charset LATIN_1 = Charset.forName("ISO-8859-1");

    static final class Alias {
        /** Path that is hardcoded in binaries. */
        final String sourcePath;
        /** Symlink path of the same length that replaces {@link #sourcePath}. */
        final String linkPath;
        /** Target of the symlink, relative to the app data directory. */
        final String linkTarget;

        Alias(String sourceSubPath, String linkName, String linkTarget) {
            this.sourcePath = SOURCE_DATA_DIR_PATH + "/" + sourceSubPath;
            this.linkPath = TARGET_DATA_DIR_PATH + "/" + linkName;
            this.linkTarget = linkTarget;
        }
    }

    static final Alias[] ALIASES = {
        new Alias("files/usr", "u", "files/usr"),
        new Alias("files/home", "hm", "files/home"),
        new Alias("cache/apt", "c", "cache/apt"),
        new Alias("files/apps/" + SOURCE_PACKAGE_NAME, "app-am-socket", "files/apps/" + TARGET_PACKAGE_NAME),
    };

    /**
     * Regex and replacement pairs that are applied in order to text files. They are also used by sed,
     * so only use syntax that is common to java and GNU extended regular expressions.
     */
    private static final String[][] TEXT_RULES = {
        {quote(SOURCE_PACKAGE_NAME) + "\\b", TARGET_PACKAGE_NAME},
        // Java class names and other apps have not been renamed, so restore them.
        {quote(TARGET_PACKAGE_NAME) + "(\\.app\\.[A-Z]|\\.app\\.(activities|api)\\.|\\.(termuxam|shared|api|boot|styling|tasker|widget|window|x11)\\b)",
            SOURCE_PACKAGE_NAME + "$1"},
        // Expand component names in shorthand notation, like "com.termux/.app.TermuxService".
        {quote(TARGET_PACKAGE_NAME) + "/\\.app\\.", TARGET_PACKAGE_NAME + "/" + SOURCE_PACKAGE_NAME + ".app."},
    };

    private TermuxPrefixRelocator() {}

    /** Relocate the content of a file. The array passed may be modified. */
    static byte[] relocate(byte[] content) {
        if (indexOf(content, SOURCE_PACKAGE_NAME.getBytes(LATIN_1), 0) < 0)
            return content;

        if (isBinary(content)) {
            for (Alias alias : ALIASES)
                replaceInPlace(content, alias.sourcePath.getBytes(LATIN_1), alias.linkPath.getBytes(LATIN_1));
            return content;
        }

        return relocateText(new String(content, LATIN_1)).getBytes(LATIN_1);
    }

    static String relocateText(String text) {
        for (String[] rule : TEXT_RULES)
            text = Pattern.compile(rule[0]).matcher(text).replaceAll(rule[1]);
        return text;
    }

    /** Get the {@code sed -E} script equivalent to {@link #relocateText(String)}. */
    static String getTextSedScript() {
        StringBuilder script = new StringBuilder();
        for (String[] rule : TEXT_RULES)
            appendSedRule(script, rule[0], rule[1].replace("$", "\\"));
        return script.toString();
    }

    /** Get the {@code sed -E} script equivalent to what {@link #relocate(byte[])} does for binary files. */
    static String getBinarySedScript() {
        StringBuilder script = new StringBuilder();
        for (Alias alias : ALIASES)
            appendSedRule(script, quote(alias.sourcePath), alias.linkPath);
        return script.toString();
    }

    private static void appendSedRule(StringBuilder script, String regex, String replacement) {
        script.append("s#").append(regex).append('#').append(replacement).append("#g\n");
    }

    private static String quote(String literal) {
        return literal.replace(".", "\\.");
    }

    private static boolean isBinary(byte[] content) {
        for (byte b : content)
            if (b == 0) return true;
        return false;
    }

    private static void replaceInPlace(byte[] content, byte[] source, byte[] target) {
        if (source.length != target.length)
            throw new IllegalStateException("The alias \"" + new String(target, LATIN_1) + "\" must have the same length as \"" + new String(source, LATIN_1) + "\"");
        for (int i = indexOf(content, source, 0); i >= 0; i = indexOf(content, source, i + source.length))
            System.arraycopy(target, 0, content, i, target.length);
    }

    private static int indexOf(byte[] content, byte[] pattern, int from) {
        outer:
        for (int i = from; i <= content.length - pattern.length; i++) {
            for (int j = 0; j < pattern.length; j++)
                if (content[i + j] != pattern[j]) continue outer;
            return i;
        }
        return -1;
    }

}
