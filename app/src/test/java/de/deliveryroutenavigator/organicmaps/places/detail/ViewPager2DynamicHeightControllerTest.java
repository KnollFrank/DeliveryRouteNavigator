package de.deliveryroutenavigator.organicmaps.places.detail;

import static org.junit.Assert.assertEquals;

import android.view.ViewGroup;

import org.junit.Test;

public class ViewPager2DynamicHeightControllerTest {

    @Test
    public void resolveTargetPagerHeight_invalidDesiredHeight_preservesCurrentLayoutHeight() {
        assertEquals(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewPager2DynamicHeightController.resolveTargetPagerHeight(
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1200, 0, true));
        assertEquals(
                1400,
                ViewPager2DynamicHeightController.resolveTargetPagerHeight(
                        1400, 1400, -10, true));
    }

    @Test
    public void resolveTargetPagerHeight_tallerPage_growsRegardlessOfAllowShrink() {
        assertEquals(
                1850,
                ViewPager2DynamicHeightController.resolveTargetPagerHeight(
                        1500, 1500, 1850, false));
        assertEquals(
                1850,
                ViewPager2DynamicHeightController.resolveTargetPagerHeight(
                        1500, 1500, 1850, true));
        assertEquals(
                1850,
                ViewPager2DynamicHeightController.resolveTargetPagerHeight(
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1500, 1850, false));
    }

    @Test
    public void resolveTargetPagerHeight_shorterPageDuringScroll_doesNotShrinkYet() {
        assertEquals(
                1850,
                ViewPager2DynamicHeightController.resolveTargetPagerHeight(
                        1850, 1850, 1500, false));
        assertEquals(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewPager2DynamicHeightController.resolveTargetPagerHeight(
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1850, 1500, false));
    }

    @Test
    public void resolveTargetPagerHeight_shorterPageWhenIdle_shrinksToDesiredHeight() {
        assertEquals(
                1500,
                ViewPager2DynamicHeightController.resolveTargetPagerHeight(
                        1850, 1850, 1500, true));
        assertEquals(
                1500,
                ViewPager2DynamicHeightController.resolveTargetPagerHeight(
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1850, 1500, true));
    }
}
