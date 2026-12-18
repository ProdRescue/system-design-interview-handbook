package dev.prodrescue.capacity;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/**
 * Back-of-the-envelope capacity math used in the handbook.
 *
 * Conventions used throughout:
 *  - One day is 86,400 seconds. Interview math usually rounds this to 100,000 (about 16% high),
 *    which is fine for sizing but is stated explicitly wherever it is used.
 *  - Storage units are decimal: 1 KB = 1,000 bytes, 1 MB = 10^6, 1 GB = 10^9, 1 TB = 10^12.
 *  - Bandwidth is reported in bits per second (network vendors size links in bits).
 */
public final class Estimate {

    public static final long SECONDS_PER_DAY = 86_400L;
    public static final long SECONDS_PER_DAY_ROUNDED = 100_000L;
    private static final MathContext MC = new MathContext(20, RoundingMode.HALF_UP);

    private Estimate() {
    }

    /** Average events per second from a daily volume. */
    public static double perSecond(double eventsPerDay) {
        return perSecond(eventsPerDay, false);
    }

    /** Average events per second, optionally using the interview rounding of 100,000 seconds per day. */
    public static double perSecond(double eventsPerDay, boolean roundedDay) {
        requireNonNegative(eventsPerDay, "eventsPerDay");
        return eventsPerDay / (roundedDay ? SECONDS_PER_DAY_ROUNDED : SECONDS_PER_DAY);
    }

    /** Peak rate = average rate multiplied by a peak factor (for example 3 for a 3x daily peak). */
    public static double peak(double averagePerSecond, double peakFactor) {
        requireNonNegative(averagePerSecond, "averagePerSecond");
        if (peakFactor < 1) {
            throw new IllegalArgumentException("peakFactor must be >= 1, got " + peakFactor);
        }
        return averagePerSecond * peakFactor;
    }

    /** Raw bytes stored for a number of records of a given size. */
    public static double storageBytes(double records, double bytesPerRecord) {
        requireNonNegative(records, "records");
        requireNonNegative(bytesPerRecord, "bytesPerRecord");
        return records * bytesPerRecord;
    }

    /**
     * Bytes stored after replication and storage overhead (indexes, tombstones, compression slack).
     * overheadFactor 1.3 means 30% overhead on top of raw data.
     */
    public static double storageBytes(double records, double bytesPerRecord, int replicationFactor, double overheadFactor) {
        if (replicationFactor < 1) {
            throw new IllegalArgumentException("replicationFactor must be >= 1, got " + replicationFactor);
        }
        if (overheadFactor < 1) {
            throw new IllegalArgumentException("overheadFactor must be >= 1, got " + overheadFactor);
        }
        return storageBytes(records, bytesPerRecord) * replicationFactor * overheadFactor;
    }

    /** Network throughput in bits per second for a request rate and payload size in bytes. */
    public static double bandwidthBitsPerSecond(double requestsPerSecond, double bytesPerRequest) {
        requireNonNegative(requestsPerSecond, "requestsPerSecond");
        requireNonNegative(bytesPerRequest, "bytesPerRequest");
        return requestsPerSecond * bytesPerRequest * 8;
    }

    /** Bytes held in cache for a working set. */
    public static double cacheBytes(double items, double bytesPerItem) {
        return storageBytes(items, bytesPerItem);
    }

    /**
     * Smallest number of nodes that can serve a peak rate when each node handles nodeCapacityPerSecond,
     * with spare capacity reserved for failures and maintenance (headroom 0.3 keeps 30% free).
     */
    public static long nodes(double peakPerSecond, double nodeCapacityPerSecond, double headroom) {
        requireNonNegative(peakPerSecond, "peakPerSecond");
        if (nodeCapacityPerSecond <= 0) {
            throw new IllegalArgumentException("nodeCapacityPerSecond must be > 0");
        }
        if (headroom < 0 || headroom >= 1) {
            throw new IllegalArgumentException("headroom must be in [0, 1), got " + headroom);
        }
        double usable = nodeCapacityPerSecond * (1 - headroom);
        return (long) Math.ceil(peakPerSecond / usable);
    }

    /** Availability of n independent replicas where any one can serve: 1 - (1 - a)^n. */
    public static double availabilityWithReplicas(double singleAvailability, int replicas) {
        if (singleAvailability < 0 || singleAvailability > 1) {
            throw new IllegalArgumentException("singleAvailability must be in [0, 1]");
        }
        if (replicas < 1) {
            throw new IllegalArgumentException("replicas must be >= 1");
        }
        return 1 - Math.pow(1 - singleAvailability, replicas);
    }

    /** Availability of a chain of dependencies that are all required: product of their availabilities. */
    public static double availabilityInSeries(double... availabilities) {
        double result = 1;
        for (double a : availabilities) {
            if (a < 0 || a > 1) {
                throw new IllegalArgumentException("availability must be in [0, 1], got " + a);
            }
            result *= a;
        }
        return result;
    }

    /** Allowed downtime per year, in minutes, for an availability target such as 0.999. */
    public static double downtimeMinutesPerYear(double availability) {
        if (availability < 0 || availability > 1) {
            throw new IllegalArgumentException("availability must be in [0, 1]");
        }
        return (1 - availability) * 365.25 * 24 * 60;
    }

    /**
     * Little's law: average concurrent requests = arrival rate x average time in system (seconds).
     * Useful for sizing connection pools and thread pools.
     */
    public static double concurrency(double arrivalsPerSecond, double latencySeconds) {
        requireNonNegative(arrivalsPerSecond, "arrivalsPerSecond");
        requireNonNegative(latencySeconds, "latencySeconds");
        return arrivalsPerSecond * latencySeconds;
    }

    /** Converts bytes to a human readable decimal string, e.g. 3.0 TB. */
    public static String humanBytes(double bytes) {
        String[] units = {"B", "KB", "MB", "GB", "TB", "PB"};
        int i = 0;
        double v = bytes;
        while (v >= 1000 && i < units.length - 1) {
            v /= 1000;
            i++;
        }
        return round(v, 2) + " " + units[i];
    }

    static String round(double v, int scale) {
        return new BigDecimal(v, MC).setScale(scale, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    private static void requireNonNegative(double v, String name) {
        if (Double.isNaN(v) || v < 0) {
            throw new IllegalArgumentException(name + " must be >= 0, got " + v);
        }
    }
}
