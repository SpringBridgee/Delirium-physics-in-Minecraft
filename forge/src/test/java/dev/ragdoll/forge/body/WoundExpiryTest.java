package dev.ragdoll.forge.body;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WoundExpiryTest {
    @Test
    void expiredWoundsDryAndTheirStainsArePreserved() {
        ListTag marks = new ListTag();
        for (String kind : new String[]{"gun", "arrow", "slash", ""}) marks.add(mark(kind, 100, 0));
        assertEquals(0, BloodMarks.dryWounds(marks, 2499));
        marks.add(mark("gun", 2400, 0));
        assertEquals(3, BloodMarks.dryWounds(marks, 2500));
        assertEquals(5, marks.size());
        for (int i = 0; i < 3; i++) assertTrue(marks.getCompound(i).getBoolean("Dried"));
        assertFalse(marks.getCompound(3).getBoolean("Dried"));
        assertFalse(marks.getCompound(4).getBoolean("Dried"));
        assertEquals(0, BloodMarks.dryWounds(marks, 2501));
    }

    @Test
    void repeatedHitsAtTheCapPreserveMarksElsewhere() {
        ListTag marks = new ListTag();
        BloodMarks.append(marks, mark("gun", 0, -3));
        for (int i = 1; i <= BloodMarks.MAX; i++) BloodMarks.append(marks, mark("gun", i, 1));
        assertEquals(BloodMarks.MAX, marks.size());
        assertEquals(-3, marks.getCompound(0).getDouble("X"));
        assertEquals(BloodMarks.MAX, marks.getCompound(marks.size() - 1).getLong("Born"));
    }

    private static CompoundTag mark(String kind, long born, double x) {
        var mark = new CompoundTag();
        mark.putString("Kind", kind);
        mark.putLong("Born", born);
        mark.putDouble("X", x);
        return mark;
    }
}
