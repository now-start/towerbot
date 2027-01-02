package io.github.nowstart.towerbot.data;

public final class Page {
    public static final int SIZE = 50;
    public static final Page EMPTY = new Page("", 0, 0);
    public final String text;
    public final int count;
    public final long next;

    Page(String text, int count, long next) {
        this.text = text;
        this.count = count;
        this.next = next;
    }
}
