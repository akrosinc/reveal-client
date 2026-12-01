package org.smartregister.reveal.p2p.transport;

import java.io.Closeable;
import java.io.InputStream;
import java.io.OutputStream;

public class Connection implements Closeable {

    private final InputStream input;
    private final OutputStream output;
    private final String peerName;
    private final Runnable onClose;

    public Connection(InputStream input, OutputStream output) {
        this(input, output, "Peer", null);
    }

    public Connection(InputStream input, OutputStream output, String peerName) {
        this(input, output, peerName, null);
    }

    public Connection(InputStream input, OutputStream output, String peerName, Runnable onClose) {
        this.input = input;
        this.output = output;
        this.peerName = peerName != null ? peerName : "Peer";
        this.onClose = onClose;
    }

    public InputStream getInput() {
        return input;
    }

    public OutputStream getOutput() {
        return output;
    }

    public String getPeerName() {
        return peerName;
    }

    @Override
    public void close() {
        try {
            input.close();
        } catch (Exception ignored) {
        }
        try {
            output.close();
        } catch (Exception ignored) {
        }
        if (onClose != null) {
            try {
                onClose.run();
            } catch (Exception ignored) {
            }
        }
    }
}
