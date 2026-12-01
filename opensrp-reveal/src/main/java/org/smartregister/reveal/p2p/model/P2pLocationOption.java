package org.smartregister.reveal.p2p.model;

public class P2pLocationOption {
    private final String id;
    private final String name;
    private final String parentName;
    private final int formCount;
    private final int structureCount;
    private final int taskCount;
    private boolean isSelected;

    public P2pLocationOption(String id, String name, String parentName, int formCount) {
        this(id, name, parentName, formCount, 0, 0, false);
    }

    public P2pLocationOption(String id, String name, String parentName, int formCount,
                             int structureCount, int taskCount, boolean isSelected) {
        this.id = id;
        this.name = name;
        this.parentName = parentName;
        this.formCount = formCount;
        this.structureCount = structureCount;
        this.taskCount = taskCount;
        this.isSelected = isSelected;
    }

    public String getId() { return id; }
    public String getName() { return name; }
    public String getParentName() { return parentName; }
    public int getFormCount() { return formCount; }
    public int getStructureCount() { return structureCount; }
    public int getTaskCount() { return taskCount; }
    public boolean isSelected() { return isSelected; }
    public void setSelected(boolean selected) { isSelected = selected; }
}
