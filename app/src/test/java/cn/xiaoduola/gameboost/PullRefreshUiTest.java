package cn.xiaoduola.gameboost;

import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowToast;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, qualifiers="w393dp-h852dp-mdpi")
public class PullRefreshUiTest {
    public static class TestPage extends ClientActivity {
        TextView row;

        @Override public void onCreate(Bundle state) {
            super.onCreate(state);
            page("测试列表");
            row = label("现有内容", 16, ThemePalette.current().text, false);
            content.addView(row);
        }

        PullRefreshLayout layout() {
            ScrollView scroll = (ScrollView) content.getParent();
            return (PullRefreshLayout) scroll.getParent();
        }
    }

    @Test public void commitsOnlyOnReleaseOfAFullDownwardPullFromTheTop() {
        try (ActivityController<TestPage> controller = Robolectric.buildActivity(TestPage.class).setup()) {
            TestPage page = controller.get();
            page.content.addView(new View(page), new LinearLayout.LayoutParams(-1, 1600));
            AtomicInteger requests = new AtomicInteger();
            page.pullToRefresh(requests::incrementAndGet);
            PullRefreshLayout layout = measure(page);
            ScrollView scroll = (ScrollView) page.content.getParent();

            scroll.scrollTo(0, 300);
            swipe(layout, 130, 380);
            assertEquals(0, requests.get());
            scroll.scrollTo(0, 0);
            swipe(layout, 130, 170);
            assertEquals(0, requests.get());

            long start = SystemClock.uptimeMillis();
            touch(layout, start, MotionEvent.ACTION_DOWN, 70, 130);
            touch(layout, start, MotionEvent.ACTION_MOVE, 250, 145);
            touch(layout, start, MotionEvent.ACTION_UP, 250, 350);
            assertEquals(0, requests.get());

            start = SystemClock.uptimeMillis();
            touch(layout, start, MotionEvent.ACTION_DOWN, 70, 130);
            touch(layout, start, MotionEvent.ACTION_MOVE, 70, 320);
            assertEquals(0, requests.get());
            touch(layout, start, MotionEvent.ACTION_CANCEL, 70, 320);
            assertFalse(layout.isRefreshing());

            swipe(layout, 130, 380);
            assertEquals(1, requests.get());
            assertTrue(layout.isRefreshing());
            swipe(layout, 130, 380);
            assertEquals(1, requests.get());
            page.finishPullRefresh();
            assertFalse(layout.isRefreshing());
        }
    }

    @Test public void entryIsSilentAndPullJoinsThePendingReadWithoutReplacingRows() throws Exception {
        try (ActivityController<TestPage> controller = Robolectric.buildActivity(TestPage.class).setup()) {
            TestPage page = controller.get();
            CountDownLatch began = new CountDownLatch(1), complete = new CountDownLatch(1);
            AtomicInteger requests = new AtomicInteger();
            Runnable refresh = () -> page.refresh(() -> {
                requests.incrementAndGet();
                began.countDown();
                assertTrue(complete.await(3, TimeUnit.SECONDS));
                return "新内容";
            }, data -> page.row.setText((String) data));
            page.pullToRefresh(refresh);
            PullRefreshLayout layout = measure(page);
            refresh.run();
            try {
                assertTrue(began.await(3, TimeUnit.SECONDS));
                assertFalse(layout.isRefreshing());
                assertEquals(View.GONE, page.message.getVisibility());
                swipe(layout, 130, 360);
                assertTrue(layout.isRefreshing());
                assertEquals("现有内容", page.row.getText().toString());
                assertEquals(1, requests.get());
            } finally {
                complete.countDown();
            }
            drainRead(page);
            assertFalse(layout.isRefreshing());
            assertEquals("新内容", page.row.getText().toString());
            assertEquals(View.GONE, page.message.getVisibility());
            assertEquals(1, requests.get());
        }
    }

    @Test public void failedPullStopsFeedbackAndEmptyNoticesTakeNoSpace() throws Exception {
        try (ActivityController<TestPage> controller = Robolectric.buildActivity(TestPage.class).setup()) {
            TestPage page = controller.get();
            Runnable refresh = () -> page.refresh(() -> { throw new IOException("fixture error"); },
                    ignored -> fail("failed read committed"));
            page.pullToRefresh(refresh);
            PullRefreshLayout layout = measure(page);
            int rowTop = page.row.getTop();
            page.message.setText("保存结果");
            measure(page);
            assertTrue(page.row.getTop() > rowTop);
            page.message.setText("");
            measure(page);
            assertEquals(rowTop, page.row.getTop());
            int toastCount = ShadowToast.shownToastCount();
            refresh.run();
            drainRead(page);
            assertEquals(toastCount, ShadowToast.shownToastCount());
            swipe(layout, 130, 360);
            drainRead(page);
            assertFalse(layout.isRefreshing());
            assertEquals(toastCount + 1, ShadowToast.shownToastCount());
            assertEquals("现有内容", page.row.getText().toString());
            assertEquals(View.GONE, page.message.getVisibility());
        }
    }

    @Test public void previousPageReadCannotCommitOrStopTheCurrentPagePull() throws Exception {
        try (ActivityController<TestPage> controller = Robolectric.buildActivity(TestPage.class).setup()) {
            TestPage page = controller.get();
            CountDownLatch finishOld = new CountDownLatch(1);
            CountDownLatch beganNew = new CountDownLatch(1), finishNew = new CountDownLatch(1);
            AtomicInteger oldUpdates = new AtomicInteger(), newUpdates = new AtomicInteger();
            page.refresh(() -> finishOld.await(3, TimeUnit.SECONDS), ignored -> oldUpdates.incrementAndGet());
            try {
                page.page("下一页");
                page.pullToRefresh(() -> page.refresh(() -> {
                    beganNew.countDown();
                    return finishNew.await(3, TimeUnit.SECONDS);
                }, ignored -> newUpdates.incrementAndGet()));
                PullRefreshLayout layout = measure(page);
                swipe(layout, 130, 360);
                finishOld.countDown();
                assertTrue(beganNew.await(3, TimeUnit.SECONDS));
                shadowOf(Looper.getMainLooper()).idle();
                assertEquals(0, oldUpdates.get());
                assertTrue(page.isRefreshing());
                assertTrue(layout.isRefreshing());
            } finally {
                finishOld.countDown();
                finishNew.countDown();
            }
            drainRead(page);
            assertEquals(1, newUpdates.get());
            assertFalse(page.layout().isRefreshing());
        }
    }

    private static PullRefreshLayout measure(TestPage page) {
        View decor = page.getWindow().getDecorView();
        decor.measure(View.MeasureSpec.makeMeasureSpec(393, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(852, View.MeasureSpec.EXACTLY));
        decor.layout(0, 0, 393, 852);
        return page.layout();
    }

    private static void drainRead(TestPage page) throws Exception {
        page.worker.submit(() -> {}).get(3, TimeUnit.SECONDS);
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static void swipe(View view, int from, int to) {
        long start = SystemClock.uptimeMillis();
        touch(view, start, MotionEvent.ACTION_DOWN, 70, from);
        touch(view, start, MotionEvent.ACTION_MOVE, 70, (from + to) / 2f);
        touch(view, start, MotionEvent.ACTION_UP, 70, to);
    }

    private static void touch(View view, long start, int action, float x, float y) {
        long delay = action == MotionEvent.ACTION_DOWN ? 0 : action == MotionEvent.ACTION_MOVE ? 60 : 120;
        MotionEvent event = MotionEvent.obtain(start, start + delay, action, x, y, 0);
        try { view.dispatchTouchEvent(event); }
        finally { event.recycle(); }
    }
}
