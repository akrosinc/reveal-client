package org.smartregister.reveal.p2p.transport;

import org.json.JSONObject;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class FormBatchStreamingTest {

    @Test
    public void streamNdjsonChunksSplitsIntoBoundedBatches() throws Exception {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 1200; i++) {
            sb.append("{\"_id\":\"id-").append(i).append("\",\"val\":").append(i).append("}\n");
            if (i == 10) {
                sb.append("\n   \n");
            }
        }
        ByteArrayInputStream in = new ByteArrayInputStream(sb.toString().getBytes(StandardCharsets.UTF_8));

        List<Integer> chunkSizes = new ArrayList<>();
        AtomicInteger totalParsed = new AtomicInteger(0);
        FormBatch.streamNdjsonChunks(in, 10L * 1024L * 1024L, 500, chunk -> {
            chunkSizes.add(chunk.size());
            for (JSONObject obj : chunk) {
                assertTrue(obj.has("_id"));
                totalParsed.incrementAndGet();
            }
        });

        assertEquals(1200, totalParsed.get());
        assertEquals(3, chunkSizes.size());
        assertEquals(Integer.valueOf(500), chunkSizes.get(0));
        assertEquals(Integer.valueOf(500), chunkSizes.get(1));
        assertEquals(Integer.valueOf(200), chunkSizes.get(2));
    }

    @Test
    public void streamNdjsonChunksRejectsOversizedEntry() throws Exception {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 50; i++) {
            sb.append("{\"_id\":\"id-").append(i).append("\",\"payload\":\"0123456789abcdef\"}\n");
        }
        ByteArrayInputStream in = new ByteArrayInputStream(sb.toString().getBytes(StandardCharsets.UTF_8));

        try {
            FormBatch.streamNdjsonChunks(in, 200L, 10, chunk -> {});
            fail("Expected IOException when stream exceeds maxBytes cap");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("too large to process safely"));
        }
    }

    @Test
    public void emitThrottledProgressSuppressesRapidIntermediateUpdatesAndEmitsFinal() {
        AtomicInteger calls = new AtomicInteger(0);
        AtomicLong lastDone = new AtomicLong(0);
        FormBatch.ProgressCallback cb = (done, total) -> {
            calls.incrementAndGet();
            lastDone.set(done);
        };

        long now = System.nanoTime();
        // First call (lastEmitNs == 0) emits
        long t1 = FormBatch.emitThrottledProgress(cb, 16384L, 100000L, 0L);
        assertEquals(1, calls.get());
        // Immediate follow-up within throttle window is suppressed
        long t2 = FormBatch.emitThrottledProgress(cb, 32768L, 100000L, t1);
        assertEquals(1, calls.get());
        assertEquals(t1, t2);
        // Final completion (done == total) always emits even within throttle window
        FormBatch.emitThrottledProgress(cb, 100000L, 100000L, now);
        assertEquals(2, calls.get());
        assertEquals(100000L, lastDone.get());
    }

    @Test
    public void validateDeclaredBatchSizeRejectsOverflowAndNonPositive() throws Exception {
        FormBatch.validateDeclaredBatchSize(1024L);
        FormBatch.validateDeclaredBatchSize(FormBatch.MAX_TOTAL_UNCOMPRESSED_BYTES);

        for (long bad : new long[]{0L, -1L, Long.MAX_VALUE, FormBatch.MAX_TOTAL_UNCOMPRESSED_BYTES + 1L}) {
            try {
                FormBatch.validateDeclaredBatchSize(bad);
                fail("Expected IOException for declared batch size: " + bad);
            } catch (IOException expected) {
                assertTrue(expected.getMessage().contains("invalid or too large"));
            }
        }
    }

    @Test
    public void streamNdjsonChunksAbortsOversizedSingleLineEarly() throws Exception {
        String hugeLine = "{\"_id\":\"1\",\"blob\":\"" + new String(new char[500]).replace('\0', 'a') + "\"}\n";
        ByteArrayInputStream in = new ByteArrayInputStream(hugeLine.getBytes(StandardCharsets.UTF_8));
        try {
            FormBatch.streamNdjsonChunks(in, 1024L * 1024L, null, 1024L * 1024L, 10, 100, chunk -> {});
            fail("Expected IOException for oversized single NDJSON line");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("too large to process safely"));
        }
    }

    @Test
    public void streamNdjsonChunksEnforcesCumulativeTotalAcrossEntries() throws Exception {
        String entryData = "{\"_id\":\"1\",\"payload\":\"0123456789abcdef0123456789abcdef\"}\n";
        long[] cumulative = new long[]{0L};
        long maxTotal = 80L;

        FormBatch.streamNdjsonChunks(
                new ByteArrayInputStream(entryData.getBytes(StandardCharsets.UTF_8)),
                1024L, cumulative, maxTotal, 10, 1000, chunk -> {}
        );
        try {
            FormBatch.streamNdjsonChunks(
                    new ByteArrayInputStream(entryData.getBytes(StandardCharsets.UTF_8)),
                    1024L, cumulative, maxTotal, 10, 1000, chunk -> {}
            );
            fail("Expected IOException when cumulative total across entries exceeds cap");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("too large to process safely"));
        }
    }

    @Test
    public void sendAndReadHelloRoundTripsProtocolVersion() throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        FormBatch.sendHello(baos, FormBatch.PROTOCOL_VERSION);

        DataInputStream dis = new DataInputStream(new ByteArrayInputStream(baos.toByteArray()));
        FormBatch.Message msg = FormBatch.readNext(dis, null, null, null);
        assertTrue(msg instanceof FormBatch.Message.Hello);
        assertEquals(FormBatch.PROTOCOL_VERSION, ((FormBatch.Message.Hello) msg).protocolVersion);
    }

    @Test
    public void validateControlFrameLengthRejectsNegativeZeroAndOversized() throws Exception {
        FormBatch.validateControlFrameLength(128);
        FormBatch.validateControlFrameLength(FormBatch.MAX_CONTROL_FRAME_BYTES);

        for (int bad : new int[]{0, -1, Integer.MIN_VALUE, FormBatch.MAX_CONTROL_FRAME_BYTES + 1}) {
            try {
                FormBatch.validateControlFrameLength(bad);
                fail("Expected IOException for control frame length: " + bad);
            } catch (IOException expected) {
                assertTrue(expected.getMessage().contains("invalid or too large"));
            }
        }

        // Also verify readNext rejects a malicious MANIFEST frame with negative length cleanly
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        java.io.DataOutputStream dos = new java.io.DataOutputStream(baos);
        dos.writeByte(3); // TYPE_MANIFEST
        dos.writeInt(-500);
        dos.flush();

        DataInputStream dis = new DataInputStream(new ByteArrayInputStream(baos.toByteArray()));
        try {
            FormBatch.readNext(dis, null, null, null);
            fail("Expected IOException for negative manifest frame length");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("invalid or too large"));
        }
    }

    @Test
    public void streamNdjsonChunksHandlesBufferBoundaryLinesAndCrlf() throws Exception {
        // Build records that cross the 16 KB internal char buffer boundary and use CRLF + no trailing newline
        String pad = new String(new char[5000]).replace('\0', 'x');
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 10; i++) {
            sb.append("{\"_id\":\"row-").append(i).append("\",\"pad\":\"").append(pad).append("\"}");
            if (i < 9) {
                sb.append("\r\n");
            }
        }
        ByteArrayInputStream in = new ByteArrayInputStream(sb.toString().getBytes(StandardCharsets.UTF_8));
        List<String> ids = new ArrayList<>();
        FormBatch.streamNdjsonChunks(in, 10L * 1024L * 1024L, 4, chunk -> {
            for (JSONObject obj : chunk) {
                ids.add(obj.getString("_id"));
                assertEquals(5000, obj.getString("pad").length());
            }
        });
        assertEquals(10, ids.size());
        assertEquals("row-0", ids.get(0));
        assertEquals("row-9", ids.get(9));
    }
}
