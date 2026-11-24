package backend.mips;

import backend.mips.data.MipsDataItem;
import backend.mips.instruction.MipsTextItem;

import java.util.ArrayList;
import java.util.List;

/**
 * MIPS 由 data 段和 text 段组成
 */
public class MipsModule {
    private List<MipsDataItem> dataItems;
    private List<MipsTextItem> textItems;

    public MipsModule() {
        this.dataItems = new ArrayList<>();
        this.textItems = new ArrayList<>();
    }

    public void addData(MipsDataItem item) {
        dataItems.add(item);
    }

    public void addText(MipsTextItem item) {
        textItems.add(item);
    }

    public List<MipsDataItem> getDataItems() {
        return dataItems;
    }

    public List<MipsTextItem> getTextItems() {
        return textItems;
    }
}
