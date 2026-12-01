package org.smartregister.reveal.p2p.sync;

import org.smartregister.reveal.p2p.sync.adapter.P2pEntityAdapter;
import org.smartregister.reveal.p2p.sync.adapter.P2pEntityRegistry;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class P2pSyncSummary implements Serializable {
    private final Map<String, Integer> sentCounts;
    private final Map<String, Integer> receivedCounts;
    private final List<P2pConflictItem> conflictsResolved;
    private final int identicalSkipped;
    private final List<String> detailsLog;

    public P2pSyncSummary(Map<String, Integer> sentCounts,
                          Map<String, Integer> receivedCounts,
                          List<P2pConflictItem> conflictsResolved,
                          int identicalSkipped,
                          List<String> detailsLog) {
        this.sentCounts = sentCounts != null ? sentCounts : Collections.emptyMap();
        this.receivedCounts = receivedCounts != null ? receivedCounts : Collections.emptyMap();
        this.conflictsResolved = conflictsResolved != null ? conflictsResolved : Collections.emptyList();
        this.identicalSkipped = identicalSkipped;
        this.detailsLog = detailsLog != null ? detailsLog : Collections.emptyList();
    }

    public Map<String, Integer> getSentCounts() { return sentCounts; }
    public Map<String, Integer> getReceivedCounts() { return receivedCounts; }
    public List<P2pConflictItem> getConflictsResolved() { return conflictsResolved; }
    public int getIdenticalSkipped() { return identicalSkipped; }
    public List<String> getDetailsLog() { return detailsLog; }

    public int totalSent() {
        int sum = 0;
        for (Integer v : sentCounts.values()) if (v != null) sum += v;
        return sum;
    }

    public int totalReceived() {
        int sum = 0;
        for (Integer v : receivedCounts.values()) if (v != null) sum += v;
        return sum;
    }

    public String sentSummaryText() {
        return formatInlineSummary(sentCounts);
    }

    public String receivedSummaryText() {
        return formatInlineSummary(receivedCounts);
    }

    private String formatInlineSummary(Map<String, Integer> counts) {
        List<String> parts = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (P2pEntityAdapter adapter : P2pEntityRegistry.adaptersSortedByOrder()) {
            Integer cObj = counts.get(adapter.getEntityType());
            int count = cObj != null ? cObj : 0;
            if (count > 0) {
                parts.add(count + " " + adapter.getDisplayLabel());
            }
            seen.add(adapter.getEntityType());
        }
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            if (!seen.contains(entry.getKey()) && entry.getValue() != null && entry.getValue() > 0) {
                parts.add(entry.getValue() + " " + P2pEntityRegistry.displayLabelFor(entry.getKey()));
            }
        }
        if (parts.isEmpty()) return "0 items";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(parts.get(i));
        }
        return sb.toString();
    }

    public String toFormattedReport() {
        StringBuilder sb = new StringBuilder();

        sb.append("📥 Received & Merged from Peer:\n");
        if (totalReceived() > 0) {
            appendCountsSection(sb, receivedCounts);
        } else {
            sb.append("  • None (Peer had no new changes for you)\n");
        }

        sb.append("\n📤 Sent to Peer:\n");
        if (totalSent() > 0) {
            appendCountsSection(sb, sentCounts);
        } else {
            sb.append("  • None (Peer already had all your data)\n");
        }

        if (!conflictsResolved.isEmpty()) {
            sb.append("\n⚖️ User-Resolved Conflicts (").append(conflictsResolved.size()).append("):\n");
            for (P2pConflictItem c : conflictsResolved) {
                String t = c.getEntityType();
                String typeName = t.isEmpty() ? "" : t.substring(0, 1).toUpperCase(Locale.ROOT) + t.substring(1);
                String choiceLabel = c.getChoice() == P2pConflictItem.ResolutionChoice.KEEP_MINE
                        ? "Kept My Version" : "Accepted Peer Version";
                sb.append("  • ").append(typeName).append(" [").append(c.getTitle()).append("]: ")
                        .append(choiceLabel).append("\n");
            }
        }

        if (identicalSkipped > 0) {
            sb.append("\n⚡ Already Up to Date:\n");
            sb.append("  • ").append(identicalSkipped).append(" records identical across both devices (skipped)\n");
        }

        return sb.toString().replaceAll("\\s+$", "");
    }

    private void appendCountsSection(StringBuilder sb, Map<String, Integer> counts) {
        Set<String> seen = new HashSet<>();
        for (P2pEntityAdapter adapter : P2pEntityRegistry.adaptersSortedByOrder()) {
            Integer cObj = counts.get(adapter.getEntityType());
            int count = cObj != null ? cObj : 0;
            if (count > 0) {
                sb.append("  • ").append(adapter.getDisplayLabel()).append(": ").append(count).append("\n");
            }
            seen.add(adapter.getEntityType());
        }
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            if (!seen.contains(entry.getKey()) && entry.getValue() != null && entry.getValue() > 0) {
                sb.append("  • ").append(P2pEntityRegistry.displayLabelFor(entry.getKey()))
                        .append(": ").append(entry.getValue()).append("\n");
            }
        }
    }
}
