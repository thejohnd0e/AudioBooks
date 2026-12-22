package com.fanok.audiobooks.fragment;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.fanok.audiobooks.service.RadioState;
import org.junit.Test;

public class RadioFragmentTest {

    @Test
    public void onlyAPressOnAPlayingStationStopsItAndNotTheSecondOfADoublePress() {
        assertTrue(RadioFragment.stopsOnPress(RadioState.Status.PLAYING, 5_000));
        assertFalse(RadioFragment.stopsOnPress(RadioState.Status.PLAYING, 300));
        assertFalse(RadioFragment.stopsOnPress(RadioState.Status.CONNECTING, 5_000));
    }
}
