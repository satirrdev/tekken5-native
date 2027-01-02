package id.satirr.tekken5native;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.os.Build;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/**
 * v0.21: Android side of the build-integrity check. Reads this
 * app's own package name and the SHA-256 fingerprints of its
 * CURRENT signing certificates, then hands both to the pure,
 * host-tested BuildIntegrity.classify(). Called from two places
 * in MainActivity so the check is not a single fragile point:
 * once when the launcher opens (result kept for Diagnostics and
 * the unofficial-build label) and again on the Play path before
 * anything boots.
 *
 * Certificate reading: GET_SIGNING_CERTIFICATES (API 28+) with
 * SigningInfo.getApkContentsSigners() - the current signers only.
 * A past certificate from a rotation history
 * (getSigningCertificateHistory) deliberately does NOT count: the
 * build is official only when a current signer matches the
 * official fingerprint exactly. On API 26-27 the legacy
 * GET_SIGNATURES path is used. Every failure returns an empty
 * signer list, which BuildIntegrity treats safely (official
 * package + unreadable signer = impersonating; any other package
 * = unofficial, never punished). The file name, install source,
 * and installer are never consulted.
 */
final class IntegrityCheck {
    private IntegrityCheck() {}

    static final class Result {
        final BuildIntegrity.Kind kind;
        final String packageName;
        /** Current signer fingerprints, lowercase hex, may be empty. */
        final List<String> signerFingerprints;

        Result(BuildIntegrity.Kind kind, String packageName,
               List<String> signerFingerprints) {
            this.kind = kind;
            this.packageName = packageName;
            this.signerFingerprints = signerFingerprints;
        }

        /** One honest Diagnostics line. */
        String diagnosticsLine() {
            StringBuilder s = new StringBuilder();
            s.append("Build integrity: ")
             .append(BuildIntegrity.label(kind))
             .append(" (package ").append(packageName)
             .append(", signer SHA-256 ");
            if (signerFingerprints.isEmpty()) {
                s.append("unreadable");
            } else {
                for (int i = 0; i < signerFingerprints.size(); i++) {
                    if (i > 0) s.append(", ");
                    s.append(signerFingerprints.get(i));
                }
            }
            s.append("). Checked when the launcher opened; Play "
                + "re-checks before booting. Source builds/forks "
                + "with their own package name are legitimate "
                + "unofficial builds and are never delayed; only "
                + "the official package name signed by another key "
                + "waits 30 seconds on Play.");
            return s.toString();
        }
    }

    static Result check(Context context) {
        String packageName = context.getPackageName();
        List<String> fingerprints = currentSignerFingerprints(context);
        return new Result(
            BuildIntegrity.classify(packageName, fingerprints),
            packageName, fingerprints);
    }

    private static List<String> currentSignerFingerprints(Context context) {
        List<String> out = new ArrayList<>();
        try {
            PackageManager pm = context.getPackageManager();
            String pkg = context.getPackageName();
            Signature[] signers = null;
            if (Build.VERSION.SDK_INT >= 28) {
                PackageInfo info = pm.getPackageInfo(pkg,
                    PackageManager.GET_SIGNING_CERTIFICATES);
                SigningInfo signing = info == null ? null
                    : info.signingInfo;
                if (signing != null)
                    signers = signing.getApkContentsSigners();
            }
            if (signers == null || signers.length == 0) {
                // API 26-27, or signing info unavailable: legacy path.
                @SuppressWarnings("deprecation")
                PackageInfo info = pm.getPackageInfo(pkg,
                    PackageManager.GET_SIGNATURES);
                if (info != null) {
                    @SuppressWarnings("deprecation")
                    Signature[] legacy = info.signatures;
                    signers = legacy;
                }
            }
            if (signers != null) {
                for (Signature sig : signers) {
                    if (sig == null) continue;
                    String fp = sha256Hex(sig.toByteArray());
                    if (!fp.isEmpty() && !out.contains(fp)) out.add(fp);
                }
            }
        } catch (Exception e) {
            // Unreadable signer: return what we have (possibly
            // empty); classification handles it safely.
        }
        return out;
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(bytes);
            StringBuilder s = new StringBuilder(digest.length * 2);
            for (byte b : digest)
                s.append(String.format(java.util.Locale.US, "%02x", b));
            return s.toString();
        } catch (Exception e) {
            return "";
        }
    }
}
