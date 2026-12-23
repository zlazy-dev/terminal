package com.termux.app;

import org.junit.Assert;
import org.junit.Test;

import java.nio.charset.Charset;

public class TermuxPrefixRelocatorTest {

    private static final Charset LATIN_1 = Charset.forName("ISO-8859-1");

    private static String relocate(String content) {
        return new String(TermuxPrefixRelocator.relocate(content.getBytes(LATIN_1)), LATIN_1);
    }

    @Test
    public void testAliasesHaveSameLengthAsSource() {
        for (TermuxPrefixRelocator.Alias alias : TermuxPrefixRelocator.ALIASES)
            Assert.assertEquals(alias.sourcePath, alias.sourcePath.length(), alias.linkPath.length());
    }

    @Test
    public void testBinary() {
        Assert.assertEquals("\u007fELF\0/data/data/com.zlazy.terminal/u/lib\0/data/data/com.zlazy.terminal/hm\0\u00ff",
            relocate("\u007fELF\0/data/data/com.termux/files/usr/lib\0/data/data/com.termux/files/home\0\u00ff"));
        Assert.assertEquals("\0/data/data/com.zlazy.terminal/app-am-socket/termux-am/am.sock\0/data/data/com.zlazy.terminal/c",
            relocate("\0/data/data/com.termux/files/apps/com.termux/termux-am/am.sock\0/data/data/com.termux/cache/apt"));
        // Too short for an alias, must not change the length
        Assert.assertEquals("\0/data/data/com.termux/files\0", relocate("\0/data/data/com.termux/files\0"));
    }

    @Test
    public void testText() {
        Assert.assertEquals("#!/data/data/com.zlazy.terminal/files/usr/bin/sh\n\u00e2\n",
            relocate("#!/data/data/com.termux/files/usr/bin/sh\n\u00e2\n"));
        Assert.assertEquals("am broadcast -a com.zlazy.terminal.app.reload_style com.zlazy.terminal",
            relocate("am broadcast -a com.termux.app.reload_style com.termux"));
    }

    @Test
    public void testTextKeepsJavaClassesAndOtherApps() {
        Assert.assertEquals("-a com.zlazy.terminal.service_wake_lock com.zlazy.terminal/com.termux.app.TermuxService",
            relocate("-a com.termux.service_wake_lock com.termux/com.termux.app.TermuxService"));
        Assert.assertEquals("com.termux.termuxam.Am stopservice com.zlazy.terminal/com.termux.app.TermuxService",
            relocate("com.termux.termuxam.Am stopservice com.termux/.app.TermuxService"));
        Assert.assertEquals("com.termux.x11 com.termux.api", relocate("com.termux.x11 com.termux.api"));
    }

    @Test
    public void testRelocateIsIdempotent() {
        String text = relocate("/data/data/com.termux/files/usr com.termux/com.termux.app.TermuxService com.termux/.app.X");
        Assert.assertEquals(text, relocate(text));
    }

}
