package dev.sprintbridge.client;

import java.io.IOException;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Stream;

/** Shared menu state; editing a preset never changes a run until Apply succeeds. */
final class OffsetEditor {
    static final int ROWS = 4;
    OffsetProfile draft = SprintBridge.currentOffsets();
    boolean flat, browsing;
    int page;
    String status = "";
    Path folder;
    List<Path> entries = Collections.emptyList();
    final Path downloads = Paths.get(System.getProperty("user.home"), "Downloads");

    final class Knob {
        final OffsetProfile.Axis axis;
        final String label;
        final int min, max;
        Knob(OffsetProfile.Axis axis) {
            this.axis=axis; label=axis==null ? "Extra last-block turn" : axis==OffsetProfile.Axis.START_VAR ? "Starting aim spread (1 = off)" : axis.label; min=axis==OffsetProfile.Axis.EDGE_TRAVEL ? OffsetProfile.LEGACY_LANDING : axis==null || axis==OffsetProfile.Axis.RELEASE_SPREAD ? 0 : 1;
            max=axis==OffsetProfile.Axis.EDGE_TRAVEL ? OffsetProfile.MAX_LANDING : axis==OffsetProfile.Axis.RELEASE_SPREAD ? 99 : 100;
        }
        int get() { return axis==null ? draft.turn : draft.level(axis); }
        String caption(int value) {
            if (axis == OffsetProfile.Axis.RELEASE_SPREAD)
                return label + "   ±" + value / 10 + "." + value % 10 + "°";
            return label + "   " + (axis == OffsetProfile.Axis.EDGE_TRAVEL && value == OffsetProfile.LEGACY_LANDING
                    ? "1.6.28" : Integer.toString(value));
        }
        void set(int v) { if (axis==null) draft.turn=v; else draft.set(axis,v); }
    }
    private Knob numberAxis;
    private int typedNumber;
    private long lastDigit;
    private boolean tenthsNext;
    boolean decimalPoint(Knob k) {
        if (k.axis != OffsetProfile.Axis.RELEASE_SPREAD) return false;
        long now = System.nanoTime();
        if (numberAxis != k || now - lastDigit > 1_200_000_000L) typedNumber = 0;
        numberAxis = k;
        lastDigit = now;
        tenthsNext = true;
        return true;
    }

    int typeDigit(Knob k, int digit) {
        long now = System.nanoTime();
        if (k.axis == OffsetProfile.Axis.RELEASE_SPREAD) {
            boolean fraction = tenthsNext && numberAxis == k && now - lastDigit <= 1_200_000_000L;
            typedNumber = fraction ? typedNumber / 10 * 10 + digit : digit * 10;
            tenthsNext = false;
            numberAxis = k;
            lastDigit = now;
            k.set(typedNumber);
            return typedNumber;
        }
        tenthsNext = false;
        if (numberAxis != k || now - lastDigit > 1_200_000_000L || typedNumber * 10 + digit > k.max) {
            typedNumber = 0;
        }
        numberAxis = k;
        lastDigit = now;
        typedNumber = typedNumber * 10 + digit;
        int value = Math.max(k.min, typedNumber);
        k.set(value);
        return value;
    }
    List<Knob> axes() {
        List<Knob> list = new ArrayList<>();
        if (!flat) list.add(new Knob(null));
        for (OffsetProfile.Axis a : OffsetProfile.Axis.values()) if (a.flat() == flat || a == OffsetProfile.Axis.EDGE_TRAVEL) list.add(new Knob(a));
        return list;
    }
    int pages() {
        int size = browsing ? entries.size() : axes().size();
        return Math.max(1, (size + ROWS - 1) / ROWS);
    }
    void turnPage(int direction) { page = Math.floorMod(page + direction, pages()); }
    void choose(boolean center) { draft = OffsetProfile.stock(center); status = "Default " + (center ? "Center" : "Side") + " loaded"; }
    void open(Path directory) throws IOException {
        List<Path> found = new ArrayList<>();
        try (Stream<Path> paths = Files.list(directory)) {
            paths.filter(p -> Files.isDirectory(p) || Files.isRegularFile(p) && p.getFileName().toString().endsWith(OffsetProfile.EXT))
                 .forEach(found::add);
        }
        found.sort(Comparator.comparing((Path p) -> !Files.isDirectory(p)).thenComparing(p -> p.getFileName().toString(), String.CASE_INSENSITIVE_ORDER));
        folder = directory; entries = found; browsing = true; page = 0; status = "";
    }
    void openDownloads() throws IOException { open(Files.isDirectory(downloads) ? downloads : downloads.getParent()); }
    void select(Path entry) throws IOException {
        if (Files.isDirectory(entry)) { open(entry); return; }
        OffsetProfile p = OffsetProfile.read(entry);
        draft = p; browsing = false; page = 0; status = "Loaded " + entry.getFileName();
    }
    void export() throws IOException {
        Files.createDirectories(downloads);
        String stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").format(LocalDateTime.now());
        Path dest = Files.createTempFile(downloads, "SpeedTelly-" + (draft.center ? "Center-" : "Side-") + stamp + "-", OffsetProfile.EXT);
        try { draft.save(dest); } catch (IOException e) { Files.deleteIfExists(dest); throw e; }
        status = "Saved in Downloads: " + dest.getFileName();
    }
    void apply() throws IOException { SprintBridge.applyOffsets(draft); }
}
