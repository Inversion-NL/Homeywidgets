package nl.inversion.homeytools.HomeyIntegration;

/** Counters for one logical upload, accumulated without retaining any request data. */
final class UploadAttempts {
    int count;
    int throttled;
    long payloadBytes;
    /** Included reading fields written across all attempts, including retries. */
    long metricsSent;

    /** Adds one transport attempt and counts metrics only when the JSON body was written. */
    void add(HomeyRestClient.Reply reply, int metrics) {
        count++;
        if (reply.status == 429) throttled++;
        payloadBytes += reply.payloadBytes;
        if (reply.payloadBytes > 0) metricsSent += metrics;
    }
}
