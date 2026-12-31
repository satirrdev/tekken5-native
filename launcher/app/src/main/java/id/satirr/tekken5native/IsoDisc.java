package id.satirr.tekken5native;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lightweight disc reader for the user's Tekken 5 PS2 ISO (v0.5).
 *
 * There is NO verification gate: no SHA-1/SHA-256, no exact-size check, and
 * no serial requirement anywhere in the import/Play path (user instruction
 * 31 Dec 2026: go straight into the game). The only disc read is the
 * optional serial from SYSTEM.CNF, used to pick the region/boot ELF
 * (USA SLUS_210.59 primary, PAL SCES_532.02 secondary); if it cannot be
 * read, callers default to USA and still boot. No Android dependencies so
 * it can be tested on the host with dummy ISOs.
 *
 * Format note: PS2 DVD discs are usually ISO9660+UDF bridges. This parser
 * reads the ISO9660 side and is deliberately tolerant about authoring
 * variants: the volume descriptor set is scanned (not just sector 16, so a
 * UDF volume recognition sequence in front of it is fine), a Joliet
 * supplementary volume descriptor (UCS-2 names) is used when the primary
 * descriptor is missing or its root has no SYSTEM.CNF, file names may be
 * lower/mixed case and may or may not carry a ";1" version suffix or a
 * trailing dot, and the root directory may span several sectors.
 */
final class IsoDisc {
    private IsoDisc() {}

    static final String USA_SERIAL = "SLUS-21059";
    static final String USA_BOOT_FILE = "SLUS_210.59";
    static final String PAL_SERIAL = "SCES-53202";
    static final String PAL_BOOT_FILE = "SCES_532.02";
    // Primary-region alias used by the UI.
    static final String EXPECTED_SERIAL = USA_SERIAL;

    private static final int SECTOR = 2048;
    /** First sector of the volume descriptor set (ISO9660 / UDF VRS). */
    private static final int FIRST_DESCRIPTOR_SECTOR = 16;
    /** Bounded scan: descriptors + any UDF recognition sequence before them. */
    private static final int LAST_DESCRIPTOR_SECTOR = 47;
    /** Cap for one directory extent read (root dirs are far smaller). */
    private static final int MAX_DIR_BYTES = 8 * 1024 * 1024;
    /** SYSTEM.CNF is a few lines; only its head is ever needed. */
    private static final int MAX_CNF_BYTES = 64 * 1024;

    /** Region for a serial, or null when unknown (caller defaults to USA). */
    static String regionOf(String serial) {
        if (USA_SERIAL.equalsIgnoreCase(serial)) return "USA";
        if (PAL_SERIAL.equalsIgnoreCase(serial)) return "PAL";
        return null;
    }

    /** Boot ELF file name for a region ("PAL" -> SCES_532.02, else USA). */
    static String bootFileOf(String region) {
        return "PAL".equals(region) ? PAL_BOOT_FILE : USA_BOOT_FILE;
    }

    /**
     * True when the file at least looks like a disc image: an ISO9660
     * volume descriptor ("CD001") or a UDF volume recognition sequence
     * ("BEA01"/"NSR02"/"NSR03") in the descriptor area. This only catches
     * files that are not disc images at all; it never checks hashes,
     * sizes, or serials.
     */
    static boolean looksLikeIsoImage(File iso) {
        if (iso == null || iso.length() < 17L * SECTOR) return false;
        try (RandomAccessFile raf = new RandomAccessFile(iso, "r")) {
            for (long sector = FIRST_DESCRIPTOR_SECTOR;
                    sector <= LAST_DESCRIPTOR_SECTOR; sector++) {
                byte[] head = readAt(raf, sector * SECTOR, 8);
                if (head == null) break;
                String id = new String(head, 1, 5, "US-ASCII");
                if ("CD001".equals(id) || "BEA01".equals(id)
                        || "NSR02".equals(id) || "NSR03".equals(id))
                    return true;
            }
        } catch (IOException ignored) {}
        return false;
    }

    /**
     * Read the serial from SYSTEM.CNF in the disc root.
     * Typical PS2 contents: "BOOT2 = cdrom0:\\SLUS_210.59;1" -> "SLUS-21059".
     * Returns null if no volume descriptor/SYSTEM.CNF/serial is found;
     * callers then default to USA and still boot.
     */
    static String readSerial(File iso) throws IOException {
        Map<String, long[]> root = listRoot(iso);
        if (root == null) return null;
        long[] cnf = root.get("SYSTEM.CNF");
        if (cnf == null) cnf = root.get("SYSTEMCNF");
        if (cnf == null) return null;
        // A zero/implausible size must not hide the serial: read the head
        // of the extent (one sector when the size field is unusable).
        int len = cnf[1] > 0 ? (int) Math.min(cnf[1], MAX_CNF_BYTES) : SECTOR;
        byte[] data = readAt(iso, cnf[0] * SECTOR, len);
        if (data == null && len > SECTOR)
            data = readAt(iso, cnf[0] * SECTOR, SECTOR);
        if (data == null) return null;
        return parseSerial(decodeCnf(data));
    }

    /** SYSTEM.CNF is plain ASCII; tolerate UTF-16 with/without a BOM. */
    private static String decodeCnf(byte[] data) throws IOException {
        if (data.length >= 2) {
            int b0 = data[0] & 0xFF, b1 = data[1] & 0xFF;
            if (b0 == 0xFF && b1 == 0xFE) return new String(data, "UTF-16LE");
            if (b0 == 0xFE && b1 == 0xFF) return new String(data, "UTF-16BE");
            // No BOM but a NUL beside every ASCII byte from the very
            // start: UTF-16 either way. (Zero padding after plain ASCII
            // text must not trigger this, so only the head is sampled
            // and the non-NUL side has to be present.)
            int le = 0, be = 0, pairs = Math.min(data.length / 2, 32);
            for (int i = 0; i < pairs; i++) {
                if (data[2 * i] != 0 && data[2 * i + 1] == 0) le++;
                if (data[2 * i] == 0 && data[2 * i + 1] != 0) be++;
            }
            if (pairs > 4 && le > pairs / 2) return new String(data, "UTF-16LE");
            if (pairs > 4 && be > pairs / 2) return new String(data, "UTF-16BE");
        }
        return new String(data, "US-ASCII");
    }

    // Disc form SLUS_210.59, serial form SLUS-21059, also SLUS_21059 /
    // SLUS-210.59. The separator may be missing but the digits may not.
    private static final Pattern SERIAL_PATTERN =
            Pattern.compile("([A-Z]{4})[_\\- ]?([0-9]{3})\\.?([0-9]{2})");
    private static final Pattern BOOT_LINE =
            Pattern.compile("^\\s*BOOT2?\\s*=.*$", Pattern.MULTILINE);

    /**
     * Serial from SYSTEM.CNF text. The BOOT2 (or BOOT) line wins over any
     * other line; spaces/tabs around '=' and CR/LF line endings are fine.
     * Falls back to the first serial-shaped token in the whole text.
     */
    static String parseSerial(String systemCnfText) {
        if (systemCnfText == null) return null;
        String upper = systemCnfText.replace("\0", "").toUpperCase(Locale.US);
        Matcher boot = BOOT_LINE.matcher(upper);
        if (boot.find()) {
            String serial = serialIn(boot.group());
            if (serial != null) return serial;
        }
        return serialIn(upper);
    }

    private static String serialIn(String text) {
        Matcher m = SERIAL_PATTERN.matcher(text);
        if (!m.find()) return null;
        return m.group(1) + "-" + m.group(2) + m.group(3);
    }

    /** One ISO9660 volume descriptor's root directory location. */
    private static final class Volume {
        final long rootLba;
        final long rootSize;
        final boolean joliet; // supplementary descriptor, UCS-2 names
        Volume(long rootLba, long rootSize, boolean joliet) {
            this.rootLba = rootLba;
            this.rootSize = rootSize;
            this.joliet = joliet;
        }
    }

    /**
     * ISO9660 root directory entries: normalized name -> {lba, size}.
     * The primary volume descriptor is preferred; supplementary (Joliet)
     * roots fill in entries the primary root lacks, and are the only
     * source when there is no usable primary descriptor at all.
     * Returns null when no ISO9660 volume descriptor is found.
     */
    static Map<String, long[]> listRoot(File iso) throws IOException {
        try (RandomAccessFile raf = new RandomAccessFile(iso, "r")) {
            List<Volume> volumes = scanVolumes(raf);
            if (volumes.isEmpty()) return null;
            Map<String, long[]> merged = null;
            for (Volume v : volumes) {
                Map<String, long[]> entries = listDir(raf, v);
                if (entries == null) continue;
                if (merged == null) {
                    merged = entries;
                } else {
                    for (Map.Entry<String, long[]> e : entries.entrySet())
                        if (!merged.containsKey(e.getKey()))
                            merged.put(e.getKey(), e.getValue());
                }
                // Primary root already has what serial/artwork lookup
                // needs; supplementary roots only fill gaps.
                if (merged.containsKey("SYSTEM.CNF")
                        || merged.containsKey("SYSTEMCNF"))
                    break;
            }
            return merged;
        }
    }

    /**
     * Scan the volume descriptor set starting at sector 16. A UDF bridge
     * may put its volume recognition sequence (BEA01/NSR02/TEA01) first,
     * so non-CD001 sectors are skipped until the ISO9660 set appears; the
     * set ends at its terminator descriptor (type 255). Primary (type 1)
     * volumes come first in the result, then supplementary (type 2).
     */
    private static List<Volume> scanVolumes(RandomAccessFile raf) throws IOException {
        List<Volume> primary = new ArrayList<>();
        List<Volume> supplementary = new ArrayList<>();
        boolean sawCd001 = false;
        for (long sector = FIRST_DESCRIPTOR_SECTOR;
                sector <= LAST_DESCRIPTOR_SECTOR; sector++) {
            byte[] desc = readAt(raf, sector * SECTOR, SECTOR);
            if (desc == null) break;
            if (!"CD001".equals(new String(desc, 1, 5, "US-ASCII"))) {
                if (sawCd001) break; // descriptor set ended without terminator
                continue;            // UDF recognition sequence etc.: keep looking
            }
            sawCd001 = true;
            int type = desc[0] & 0xFF;
            if (type == 255) break; // volume descriptor set terminator
            if (type != 1 && type != 2) continue; // e.g. boot record: skip
            // Root directory record sits at offset 156 in both PVD and SVD.
            int rootRecordLen = desc[156] & 0xFF;
            if (rootRecordLen < 34) continue;
            long rootLba = u32le(desc, 156 + 2);
            long rootSize = u32le(desc, 156 + 10);
            if (rootLba <= 0) continue;
            if (type == 1) {
                primary.add(new Volume(rootLba, rootSize, false));
            } else {
                supplementary.add(new Volume(rootLba, rootSize, isJoliet(desc)));
            }
        }
        primary.addAll(supplementary);
        return primary;
    }

    /** Joliet SVDs carry a UCS-2 escape sequence (%/@, %/C or %/E) at 88. */
    private static boolean isJoliet(byte[] svd) {
        return svd[88] == 0x25 && svd[89] == 0x2F
                && (svd[90] == 0x40 || svd[90] == 0x43 || svd[90] == 0x45);
    }

    /**
     * Parse one root directory extent. The extent is read contiguously, so
     * multi-sector roots work and even a record straddling a sector
     * boundary (not produced by conforming authoring tools) still parses.
     * Zero padding at a sector end skips to the next sector, as ISO9660
     * requires; a malformed record resynchronizes the same way instead of
     * abandoning the rest of the directory.
     */
    private static Map<String, long[]> listDir(RandomAccessFile raf, Volume volume)
            throws IOException {
        long size = volume.rootSize > 0 ? volume.rootSize : SECTOR;
        int len = (int) Math.min(size, MAX_DIR_BYTES);
        byte[] dir = readAt(raf, volume.rootLba * SECTOR, len);
        if (dir == null && len > SECTOR)
            dir = readAt(raf, volume.rootLba * SECTOR, SECTOR);
        if (dir == null) return null;
        Map<String, long[]> map = new HashMap<>();
        Set<String> dirNames = new HashSet<>();
        int off = 0;
        while (off < dir.length) {
            int recLen = dir[off] & 0xFF;
            if (recLen == 0) { // padding to the end of this sector
                off = (off / SECTOR + 1) * SECTOR;
                continue;
            }
            if (recLen < 34 || off + recLen > dir.length) {
                off = (off / SECTOR + 1) * SECTOR; // resync at next sector
                continue;
            }
            int nameLen = dir[off + 32] & 0xFF;
            if (nameLen > 0 && 33 + nameLen <= recLen) {
                // "." and ".." are single bytes 0x00 / 0x01, also in Joliet.
                boolean dotEntry = nameLen == 1
                        && (dir[off + 33] == 0 || dir[off + 33] == 1);
                if (!dotEntry) {
                    String raw = volume.joliet
                            ? new String(dir, off + 33, nameLen, "UTF-16BE")
                            : new String(dir, off + 33, nameLen, "ISO-8859-1");
                    String name = normalize(raw);
                    boolean isDir = (dir[off + 25] & 0x02) != 0;
                    if (!name.isEmpty() && !name.equals(".") && !name.equals("..")) {
                        // Keep the first entry, except a file replaces a
                        // same-named directory entry seen earlier.
                        if (!map.containsKey(name)
                                || (dirNames.contains(name) && !isDir)) {
                            map.put(name, new long[]{
                                    u32le(dir, off + 2), u32le(dir, off + 10)});
                            if (isDir) dirNames.add(name);
                            else dirNames.remove(name);
                        }
                    }
                }
            }
            off += recLen;
        }
        return map;
    }

    /**
     * "SYSTEM.CNF;1" / "system.cnf" / "System.Cnf." -> "SYSTEM.CNF".
     * Case, version suffix and trailing dots/spaces are all optional in
     * the wild, so none of them may hide a file from lookup.
     */
    static String normalize(String raw) {
        if (raw == null) return "";
        String n = raw.trim().toUpperCase(Locale.US);
        int semi = n.indexOf(';');
        if (semi >= 0) n = n.substring(0, semi);
        while (n.endsWith(".") || n.endsWith(" "))
            n = n.substring(0, n.length() - 1);
        return n.trim();
    }

    static byte[] readAt(File f, long pos, int len) throws IOException {
        try (RandomAccessFile raf = new RandomAccessFile(f, "r")) {
            return readAt(raf, pos, len);
        }
    }

    private static byte[] readAt(RandomAccessFile raf, long pos, int len) throws IOException {
        if (pos < 0 || len < 0 || pos + len > raf.length()) return null;
        byte[] buf = new byte[len];
        raf.seek(pos);
        raf.readFully(buf);
        return buf;
    }

    private static long u32le(byte[] b, int off) {
        return (b[off] & 0xFFL) | ((b[off + 1] & 0xFFL) << 8)
                | ((b[off + 2] & 0xFFL) << 16) | ((b[off + 3] & 0xFFL) << 24);
    }
}
