package link.intertop.audiobooks.pojo;

public class EqualizerSettings {
    public int[] seekbarpos = new int[5];
    public int presetPos;
    public short reverbPreset;
    public short bassStrength;
    public boolean equalizerEnabled;
    /** Absent in settings saved before they existed: 0, the centre, and off. */
    public int balance;
    public boolean nightSound;
    /** The radio's percent more volume, 0 to 300; absent in settings saved before it existed: 0, none. */
    public int boost;
    /**
     * Saved since the switch covers the whole window and the room is the app's own; before, the balance, the night sound
     * and the boost played with the switch off too, and the room was not heard at all.
     */
    public boolean wholeSwitch;

    /**
     * Settings of the older form, once: with the switch off but something heard all the same, it goes on, and what it
     * did hold back goes flat; the room, turned up and never heard, goes to none: the sound stays as it was. Returns
     * whether anything changed.
     */
    boolean takeWholeSwitch(boolean booksBoosted) {
        if (wholeSwitch) {
            return false;
        }
        wholeSwitch = true;
        boolean unheardRoom = reverbPreset != 0;
        reverbPreset = 0;
        if (equalizerEnabled || balance == 0 && !nightSound && boost <= 0 && !booksBoosted) {
            return unheardRoom;
        }
        equalizerEnabled = true;
        seekbarpos = new int[5];
        presetPos = 0;
        bassStrength = 0;
        return true;
    }
}
