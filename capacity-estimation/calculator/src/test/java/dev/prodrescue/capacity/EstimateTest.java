package dev.prodrescue.capacity;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Standalone test runner: no build tool or test framework required.
 * Exit code 0 means every check passed; 1 means at least one failed.
 */
public final class EstimateTest {

    private static int passed = 0;
    private static final List<String> failures = new ArrayList<>();

    public static void main(String[] args) {
        check("perSecond uses 86,400 s/day", close(Estimate.perSecond(86_400), 1.0));
        check("perSecond: 100M writes/day", close(Estimate.perSecond(100_000_000), 1157.4074, 1e-3));
        check("perSecond rounded day: 100M/day", close(Estimate.perSecond(100_000_000, true), 1000.0));
        check("peak multiplies by factor", close(Estimate.peak(1157.4074, 3), 3472.2222, 1e-3));
        check("peak factor below 1 rejected", throwsIAE(() -> Estimate.peak(10, 0.5)));
        check("negative input rejected", throwsIAE(() -> Estimate.perSecond(-1)));

        check("storage raw: 6e9 x 500 B = 3 TB", close(Estimate.storageBytes(6_000_000_000d, 500), 3e12));
        check("storage with RF 3 and 30% overhead = 11.7 TB",
                close(Estimate.storageBytes(6_000_000_000d, 500, 3, 1.3), 11.7e12, 1));
        check("replication 0 rejected", throwsIAE(() -> Estimate.storageBytes(1, 1, 0, 1)));
        check("humanBytes formats TB", Estimate.humanBytes(3e12).equals("3 TB"));
        check("humanBytes formats GB", Estimate.humanBytes(4.32e9).equals("4.32 GB"));

        check("bandwidth: 11,574 rps x 500 B = 46.3 Mbps",
                close(Estimate.bandwidthBitsPerSecond(11_574, 500) / 1e6, 46.296, 1e-3));

        check("nodes: 11,574 peak / (5,000 x 0.7) = 4", Estimate.nodes(11_574, 5_000, 0.3) == 4);
        check("nodes: exact fit needs no extra node", Estimate.nodes(3_500, 5_000, 0.3) == 1);
        check("nodes: headroom 1 rejected", throwsIAE(() -> Estimate.nodes(1, 1, 1)));

        check("availability: 2 replicas of 99% = 99.99%", close(Estimate.availabilityWithReplicas(0.99, 2), 0.9999, 1e-12));
        check("availability in series multiplies", close(Estimate.availabilityInSeries(0.999, 0.999, 0.999), 0.997003, 1e-9));
        check("downtime: 99.9% = 525.96 min/year", close(Estimate.downtimeMinutesPerYear(0.999), 525.96, 0.01));
        check("downtime: 99.99% = 52.6 min/year", close(Estimate.downtimeMinutesPerYear(0.9999), 52.596, 0.01));

        check("Little's law: 2,000 rps x 25 ms = 50 concurrent", close(Estimate.concurrency(2_000, 0.025), 50));

        // CLI checks: the commands documented in worked-examples.md must print these values.
        check("CLI qps", cli("qps", "--per-day", "100000000", "--peak-factor", "3")
                .equals("average per second: 1157.41\npeak per second:    3472.22\n"));
        check("CLI storage", cli("storage", "--records", "6000000000", "--bytes", "500", "--replication", "3", "--overhead", "1.3")
                .equals("raw:   3 TB\ntotal: 11.7 TB (replication 3, overhead x1.3)\n"));
        check("CLI nodes", cli("nodes", "--peak", "11574", "--node-capacity", "5000", "--headroom", "0.3").equals("nodes: 4\n"));

        System.out.println();
        System.out.println("passed: " + passed + ", failed: " + failures.size());
        if (!failures.isEmpty()) {
            failures.forEach(f -> System.out.println("FAILED: " + f));
            System.exit(1);
        }
    }

    private static String cli(String... args) {
        PrintStream original = System.out;
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        System.setOut(new PrintStream(buf));
        try {
            Cli.main(args);
        } finally {
            System.setOut(original);
        }
        return buf.toString().replace("\r\n", "\n");
    }

    private static boolean close(double a, double b) {
        return close(a, b, 1e-9);
    }

    private static boolean close(double a, double b, double eps) {
        return Math.abs(a - b) <= eps;
    }

    private static boolean throwsIAE(Runnable r) {
        try {
            r.run();
            return false;
        } catch (IllegalArgumentException e) {
            return true;
        }
    }

    private static void check(String name, boolean ok) {
        if (ok) {
            passed++;
            System.out.println("ok   - " + name);
        } else {
            failures.add(name);
            System.out.println("FAIL - " + name);
        }
    }
}
