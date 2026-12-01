package org.smartregister.reveal.p2p.model;

public class P2pFormField {
    private final String label;
    private final String value;

    public P2pFormField(String label, String value) {
        this.label = label;
        this.value = value;
    }

    public String getLabel() {
        return label;
    }

    public String getValue() {
        return value;
    }
}
