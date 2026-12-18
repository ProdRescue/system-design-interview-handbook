package dev.prodrescue.capacity;

import java.util.HashMap;
import java.util.Map;

/**
 * Command line front end.
 *
 *   java -cp out dev.prodrescue.capacity.Cli qps --per-day 100000000 [--rounded-day] [--peak-factor 3]
 *   java -cp out dev.prodrescue.capacity.Cli storage --records 6000000000 --bytes 500 [--replication 3] [--overhead 1.3]
 *   java -cp out dev.prodrescue.capacity.Cli bandwidth --rps 11574 --bytes 500
 *   java -cp out dev.prodrescue.capacity.Cli nodes --peak 11574 --node-capacity 5000 --headroom 0.3
 *   java -cp out dev.prodrescue.capacity.Cli availability --target 0.999
 *   java -cp out dev.prodrescue.capacity.Cli concurrency --rps 2000 --latency-ms 25
 */
public final class Cli {

    private Cli() {
    }

    public static void main(String[] args) {
        if (args.length == 0) {
            usage();
            System.exit(2);
        }
        Map<String, String> opts = new HashMap<>();
        for (int i = 1; i < args.length; i++) {
            String a = args[i];
            if (!a.startsWith("--")) {
                fail("Unexpected argument: " + a);
            }
            String key = a.substring(2);
            if (key.equals("rounded-day")) {
                opts.put(key, "true");
            } else if (i + 1 < args.length) {
                opts.put(key, args[++i]);
            } else {
                fail("Missing value for --" + key);
            }
        }
        try {
            switch (args[0]) {
                case "qps" -> {
                    double avg = Estimate.perSecond(num(opts, "per-day"), opts.containsKey("rounded-day"));
                    System.out.println("average per second: " + Estimate.round(avg, 2));
                    if (opts.containsKey("peak-factor")) {
                        System.out.println("peak per second:    " + Estimate.round(Estimate.peak(avg, num(opts, "peak-factor")), 2));
                    }
                }
                case "storage" -> {
                    int rf = opts.containsKey("replication") ? (int) num(opts, "replication") : 1;
                    double oh = opts.containsKey("overhead") ? num(opts, "overhead") : 1;
                    double raw = Estimate.storageBytes(num(opts, "records"), num(opts, "bytes"));
                    double total = Estimate.storageBytes(num(opts, "records"), num(opts, "bytes"), rf, oh);
                    System.out.println("raw:   " + Estimate.humanBytes(raw));
                    System.out.println("total: " + Estimate.humanBytes(total) + " (replication " + rf + ", overhead x" + oh + ")");
                }
                case "bandwidth" -> {
                    double bps = Estimate.bandwidthBitsPerSecond(num(opts, "rps"), num(opts, "bytes"));
                    System.out.println("bandwidth: " + Estimate.round(bps / 1_000_000, 2) + " Mbps (" + Estimate.round(bps, 0) + " bit/s)");
                }
                case "nodes" -> {
                    double headroom = opts.containsKey("headroom") ? num(opts, "headroom") : 0;
                    System.out.println("nodes: " + Estimate.nodes(num(opts, "peak"), num(opts, "node-capacity"), headroom));
                }
                case "availability" -> {
                    double target = num(opts, "target");
                    System.out.println("downtime per year: " + Estimate.round(Estimate.downtimeMinutesPerYear(target), 1) + " minutes");
                }
                case "concurrency" -> {
                    double c = Estimate.concurrency(num(opts, "rps"), num(opts, "latency-ms") / 1000);
                    System.out.println("concurrent requests: " + Estimate.round(c, 2));
                }
                default -> {
                    usage();
                    System.exit(2);
                }
            }
        } catch (IllegalArgumentException e) {
            fail(e.getMessage());
        }
    }

    private static double num(Map<String, String> opts, String key) {
        String v = opts.get(key);
        if (v == null) {
            throw new IllegalArgumentException("Missing --" + key);
        }
        try {
            return Double.parseDouble(v.replace("_", ""));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Not a number for --" + key + ": " + v);
        }
    }

    private static void fail(String msg) {
        System.err.println("error: " + msg);
        System.exit(2);
    }

    private static void usage() {
        System.err.println("""
            Usage:
              qps --per-day N [--rounded-day] [--peak-factor F]
              storage --records N --bytes B [--replication R] [--overhead O]
              bandwidth --rps N --bytes B
              nodes --peak N --node-capacity C [--headroom H]
              availability --target A
              concurrency --rps N --latency-ms L""");
    }
}
