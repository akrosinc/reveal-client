package org.smartregister.reveal.p2p.transport;

public interface P2pTransferListener {
    void onIncomingZipStarted(long totalBytes);

    void onIncomingZipProgress(long received, long total);

    void onIncomingBatchComplete(FormBatch.Message.Batch batch);

    void onAckReceived(int count);

    void onConnectionClosed(String reason);

    default void onIncomingImportStatus(String statusText) {
    }

    default void onPeerCountChanged(int connectedCount) {
    }

    default void onManifestReceived(Connection conn, String manifestJson) {
    }

    default void onDoneReceived(Connection conn) {
    }
}
