package dev.ruraam.apkarchy;

import org.junit.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.*;

/** Deterministic lifecycle tests using a controllable Presenter backend. */
public final class PresenterLifecycleCoordinatorTest {
    private static final long WAIT_SECONDS = 3;

    private static class FakePresenter implements PresenterLifecycleCoordinator.Presenter {
        final CountDownLatch closeRequested = new CountDownLatch(1);
        final CountDownLatch destroyed = new CountDownLatch(1);
        volatile Runnable completion;
        volatile boolean autoDestroy;
        final AtomicInteger destroyCount = new AtomicInteger();

        @Override public void closeAsync(Runnable callback, String dropReason) {
            completion = callback;
            closeRequested.countDown();
            if (autoDestroy) finishDestroy();
        }

        void finishDestroy() {
            if (destroyCount.incrementAndGet() != 1) return;
            destroyed.countDown();
            Runnable callback = completion;
            if (callback != null) callback.run();
        }
    }

    private static final class QueuedFramePresenter extends FakePresenter {
        final ArrayDeque<Long> queuedFrames = new ArrayDeque<>();
        final List<String> events = new ArrayList<>();
        final AtomicInteger posts = new AtomicInteger();
        boolean guestFramesEnabled = true;

        void pauseGuestFrames() {
            guestFramesEnabled = false;
            while (!queuedFrames.isEmpty()) {
                long sequence = queuedFrames.removeFirst();
                events.add("APKARCHY_PRESENT_DROPPED seq=" + sequence
                        + " reason=uml-guest-stopped");
            }
        }

        void resumeGuestFrames() { guestFramesEnabled = true; }

        void submitFrame(long sequence) {
            if (guestFramesEnabled) posts.incrementAndGet();
            else events.add("APKARCHY_PRESENT_DROPPED seq=" + sequence
                    + " reason=uml-guest-stopped");
        }

        @Override public void closeAsync(Runnable callback, String dropReason) {
            while (!queuedFrames.isEmpty()) {
                long sequence = queuedFrames.removeFirst();
                events.add("APKARCHY_PRESENT_DROPPED seq=" + sequence
                        + " reason=" + dropReason);
            }
            super.closeAsync(callback, dropReason);
            finishDestroy();
        }
    }

    private static final class BlockingPostPresenter extends FakePresenter {
        final CountDownLatch postEntered = new CountDownLatch(1);
        final CountDownLatch releasePost = new CountDownLatch(1);
        final CountDownLatch closeReturned = new CountDownLatch(1);

        void startBlockedPost() {
            Thread worker = new Thread(() -> {
                postEntered.countDown();
                try { releasePost.await(); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                if (completion != null) finishDestroy();
            }, "fake-native-post");
            worker.setDaemon(true);
            worker.start();
        }

        @Override public void closeAsync(Runnable callback, String dropReason) {
            super.closeAsync(callback, dropReason);
            closeReturned.countDown();
        }
    }

    private static final class Fixture {
        final ExecutorService executor = Executors.newSingleThreadExecutor();
        final AtomicInteger creations = new AtomicInteger();
        final AtomicReference<FakePresenter> last = new AtomicReference<>();
        final PresenterLifecycleCoordinator<String, FakePresenter> lifecycle;

        Fixture() {
            lifecycle = new PresenterLifecycleCoordinator<>(executor, executor,
                    (surface, width, height, generation, presenterId) -> {
                        creations.incrementAndGet();
                        FakePresenter p = new FakePresenter();
                        p.autoDestroy = true;
                        last.set(p);
                        return p;
                    }, surface -> true, message -> {}, () -> {});
        }

        void attach(String name, PresenterLifecycleCoordinator.Listener<String> listener)
                throws Exception {
            lifecycle.request(name, 640, 480, listener);
            awaitState(PresenterLifecycleCoordinator.State.ACTIVE);
        }

        void awaitState(PresenterLifecycleCoordinator.State expected) throws Exception {
            PresenterLifecycleCoordinatorTest.awaitState(lifecycle, expected);
        }

        void close() {
            lifecycle.shutdown();
            executor.shutdown();
        }
    }

    private static void awaitState(
            PresenterLifecycleCoordinator<String, FakePresenter> lifecycle,
            PresenterLifecycleCoordinator.State expected) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);
        while (lifecycle.state() != expected && System.nanoTime() < deadline) {
            TimeUnit.MILLISECONDS.sleep(10);
        }
        assertEquals("Timed out waiting for coordinator state", expected, lifecycle.state());
    }

    private static void awaitDestroyOrFail(
            CountDownLatch destroyed,
            PresenterLifecycleCoordinator<String, FakePresenter> lifecycle,
            AtomicInteger ready,
            AtomicReference<FakePresenter> made) throws InterruptedException {
        if (destroyed.await(WAIT_SECONDS, TimeUnit.SECONDS)) return;
        FakePresenter presenter = made.get();
        String diagnostic = "Timed out waiting for abandoned Presenter destruction"
                + ", coordinatorState=" + lifecycle.state()
                + ", ready=" + ready.get()
                + ", made=" + (presenter != null)
                + ", destroyCount=" + (presenter == null
                        ? "unavailable" : presenter.destroyCount.get())
                + ", destroyedLatchCount=" + destroyed.getCount();
        System.err.println("APKARCHY_P3_TEST_DIAGNOSTIC " + diagnostic);
        fail(diagnostic);
    }

    @Test public void blockedNativePostDoesNotBlockDetachAndDestroyWaitsForPost() throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        BlockingPostPresenter backend = new BlockingPostPresenter();
        AtomicInteger creations = new AtomicInteger();
        AtomicReference<FakePresenter> replacement = new AtomicReference<>();
        PresenterLifecycleCoordinator<String, FakePresenter> lifecycle =
                new PresenterLifecycleCoordinator<>(executor, executor,
                        (s, w, h, g, id) -> {
                            if (creations.incrementAndGet() == 1) return backend;
                            FakePresenter next = new FakePresenter();
                            next.autoDestroy = true;
                            replacement.set(next);
                            return next;
                        }, surface -> true, message -> {}, () -> {});
        lifecycle.request("surface-A", 640, 480, null);
        awaitState(lifecycle, PresenterLifecycleCoordinator.State.ACTIVE);

        backend.startBlockedPost();
        assertTrue(backend.postEntered.await(WAIT_SECONDS, TimeUnit.SECONDS));
        CountDownLatch detachReturned = new CountDownLatch(1);
        AtomicReference<Throwable> detachFailure = new AtomicReference<>();
        Thread detachCaller = new Thread(() -> {
            try {
                lifecycle.request(null, 0, 0, null);
            } catch (Throwable failure) {
                detachFailure.set(failure);
            } finally {
                detachReturned.countDown();
            }
        }, "test-detach-caller");
        detachCaller.setDaemon(true);
        detachCaller.start();

        boolean returnedWhilePostBlocked = detachReturned.await(WAIT_SECONDS, TimeUnit.SECONDS);
        if (!returnedWhilePostBlocked) {
            backend.releasePost.countDown();
            fail("detach did not return while the native post remained blocked");
        }
        assertNull("detach callback must not fail", detachFailure.get());
        assertEquals("native post must still be blocked when detach returns",
                1L, backend.releasePost.getCount());
        assertTrue(backend.closeReturned.await(WAIT_SECONDS, TimeUnit.SECONDS));
        assertEquals(PresenterLifecycleCoordinator.State.RETIRING, lifecycle.state());
        assertEquals(1L, backend.destroyed.getCount());
        lifecycle.request("surface-B", 800, 600, null);
        assertEquals("replacement creation must wait for nativeDestroy", 1, creations.get());

        backend.releasePost.countDown();
        assertTrue(backend.destroyed.await(WAIT_SECONDS, TimeUnit.SECONDS));
        awaitState(lifecycle, PresenterLifecycleCoordinator.State.ACTIVE);
        assertEquals(1, backend.destroyCount.get());
        assertEquals(2, creations.get());
        assertNotNull(replacement.get());
        assertEquals(PresenterLifecycleCoordinator.State.ACTIVE, lifecycle.state());
        lifecycle.shutdown();
        assertTrue(executor.awaitTermination(WAIT_SECONDS, TimeUnit.SECONDS));
    }

    @Test public void detachDuringCreatingNeverPublishesCreatedPresenter() throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        CountDownLatch createEntered = new CountDownLatch(1);
        CountDownLatch allowCreate = new CountDownLatch(1);
        CountDownLatch abandonedDestroyed = new CountDownLatch(1);
        AtomicInteger ready = new AtomicInteger();
        AtomicReference<FakePresenter> made = new AtomicReference<>();
        PresenterLifecycleCoordinator<String, FakePresenter> lifecycle =
                new PresenterLifecycleCoordinator<>(executor, executor,
                        (surface, width, height, generation, id) -> {
                            createEntered.countDown();
                            try {
                                allowCreate.await();
                            } catch (InterruptedException e) {
                                Thread.currentThread().interrupt();
                                throw new IllegalStateException(e);
                            }
                            FakePresenter p = new FakePresenter() {
                                @Override public void closeAsync(Runnable callback, String dropReason) {
                                    super.closeAsync(callback, dropReason);
                                    finishDestroy();
                                    abandonedDestroyed.countDown();
                                }
                            };
                            made.set(p);
                            return p;
                        }, surface -> true, message -> {}, () -> {});
        lifecycle.request("surface-A", 640, 480, new PresenterLifecycleCoordinator.Listener<String>() {
            @Override public void onReady(String s, int w, int h, long g) { ready.incrementAndGet(); }
            @Override public void onFailed(String s, String reason) { fail(reason); }
        });
        assertTrue(createEntered.await(WAIT_SECONDS, TimeUnit.SECONDS));
        lifecycle.request(null, 0, 0, null);
        allowCreate.countDown();
        awaitDestroyOrFail(abandonedDestroyed, lifecycle, ready, made);
        awaitState(lifecycle, PresenterLifecycleCoordinator.State.IDLE);

        assertEquals(0, ready.get());
        assertNotNull(made.get());
        assertEquals(1, made.get().destroyCount.get());
        assertEquals(PresenterLifecycleCoordinator.State.IDLE, lifecycle.state());
        lifecycle.shutdown();
        assertTrue(executor.awaitTermination(WAIT_SECONDS, TimeUnit.SECONDS));
    }


    @Test public void creatingRequestsAreLastWinsAndAbandonedIdsStayUnique() throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        CountDownLatch firstCreateEntered = new CountDownLatch(1);
        CountDownLatch allowFirstCreate = new CountDownLatch(1);
        AtomicInteger ready = new AtomicInteger();
        AtomicInteger creations = new AtomicInteger();
        java.util.List<Long> generations = new java.util.concurrent.CopyOnWriteArrayList<>();
        java.util.List<Long> presenterIds = new java.util.concurrent.CopyOnWriteArrayList<>();
        AtomicReference<String> publishedSurface = new AtomicReference<>();
        CountDownLatch surfaceCPublished = new CountDownLatch(1);
        PresenterLifecycleCoordinator<String, FakePresenter> lifecycle =
                new PresenterLifecycleCoordinator<>(executor, executor,
                        (surface, width, height, generation, id) -> {
                            int ordinal = creations.incrementAndGet();
                            generations.add(generation);
                            presenterIds.add(id);
                            if (ordinal == 1) {
                                firstCreateEntered.countDown();
                                try { allowFirstCreate.await(); }
                                catch (InterruptedException e) {
                                    Thread.currentThread().interrupt();
                                    throw new IllegalStateException(e);
                                }
                            }
                            FakePresenter p = new FakePresenter() {
                                @Override public void closeAsync(Runnable callback, String dropReason) {
                                    super.closeAsync(callback, dropReason);
                                    finishDestroy();
                                }
                            };
                            return p;
                        }, surface -> true, message -> {}, () -> {});
        lifecycle.request("surface-A", 640, 480, new PresenterLifecycleCoordinator.Listener<String>() {
            @Override public void onReady(String s, int w, int h, long g) {
                ready.incrementAndGet(); publishedSurface.set(s);
            }
            @Override public void onFailed(String s, String reason) { fail(reason); }
        });
        assertTrue(firstCreateEntered.await(WAIT_SECONDS, TimeUnit.SECONDS));
        lifecycle.request("surface-B", 800, 600, null);
        lifecycle.request("surface-C", 1024, 768,
                new PresenterLifecycleCoordinator.Listener<String>() {
                    @Override public void onReady(String s, int w, int h, long g) {
                        ready.incrementAndGet(); publishedSurface.set(s);
                        if ("surface-C".equals(s)) surfaceCPublished.countDown();
                    }
                    @Override public void onFailed(String s, String reason) { fail(reason); }
                });
        allowFirstCreate.countDown();

        if (!surfaceCPublished.await(WAIT_SECONDS, TimeUnit.SECONDS)) {
            String diagnostic = "Timed out waiting for surface-C onReady"
                    + ", coordinatorState=" + lifecycle.state()
                    + ", ready=" + ready.get()
                    + ", publishedSurface=" + publishedSurface.get()
                    + ", creations=" + creations.get();
            System.err.println("APKARCHY_P3_TEST_DIAGNOSTIC " + diagnostic);
            fail(diagnostic);
        }
        assertEquals(PresenterLifecycleCoordinator.State.ACTIVE, lifecycle.state());
        assertEquals("surface-C", publishedSurface.get());
        assertEquals(1, ready.get());
        assertEquals(2, creations.get());
        assertEquals("unpublished candidate and replacement may share the next public generation",
                generations.get(0), generations.get(1));
        assertNotEquals("each native Presenter instance has a unique diagnostic identity",
                presenterIds.get(0), presenterIds.get(1));
        lifecycle.shutdown();
        assertTrue(executor.awaitTermination(WAIT_SECONDS, TimeUnit.SECONDS));
    }

    @Test public void umlGuestStopDropsQueuedFrameAndReusesActivePresenterOnRestart()
            throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        QueuedFramePresenter queued = new QueuedFramePresenter();
        AtomicInteger creations = new AtomicInteger();
        PresenterLifecycleCoordinator<String, QueuedFramePresenter> lifecycle =
                new PresenterLifecycleCoordinator<>(executor, executor,
                        (surface, width, height, generation, id) -> {
                            creations.incrementAndGet();
                            return queued;
                        }, surface -> true, message -> {}, () -> {});
        lifecycle.request("surface-A", 640, 480, null);
        awaitState(lifecycle, PresenterLifecycleCoordinator.State.ACTIVE);

        queued.queuedFrames.addLast(4242L);
        queued.pauseGuestFrames();

        assertEquals("guest stop must not post a final frozen frame", 0, queued.posts.get());
        assertTrue("queued frame must be removed", queued.queuedFrames.isEmpty());
        assertEquals(1, queued.events.size());
        assertEquals("APKARCHY_PRESENT_DROPPED seq=4242 reason=uml-guest-stopped",
                queued.events.get(0));
        assertEquals("guest stop must preserve the active Presenter",
                PresenterLifecycleCoordinator.State.ACTIVE, lifecycle.state());
        assertEquals(0, queued.destroyCount.get());
        assertEquals(1, creations.get());
        assertSame("guest stop must retain the exact active Presenter instance",
                queued, lifecycle.snapshot().presenter);

        queued.submitFrame(4243L);
        assertEquals("frames remain blocked while guest is stopped", 0, queued.posts.get());
        assertEquals("APKARCHY_PRESENT_DROPPED seq=4243 reason=uml-guest-stopped",
                queued.events.get(1));

        queued.resumeGuestFrames();
        queued.submitFrame(4244L);
        assertEquals("same Presenter must accept frames after guest restart", 1, queued.posts.get());
        assertEquals(1, creations.get());
        assertSame("guest restart must reuse the exact same Presenter instance",
                queued, lifecycle.snapshot().presenter);

        lifecycle.shutdown();
        assertEquals(1, queued.destroyCount.get());
        assertEquals(PresenterLifecycleCoordinator.State.STOPPED, lifecycle.state());
        assertTrue(executor.awaitTermination(WAIT_SECONDS, TimeUnit.SECONDS));
    }

    @Test public void serviceShutdownDuringRetiringCannotCreateQueuedReplacement() throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        AtomicInteger creations = new AtomicInteger();
        AtomicReference<FakePresenter> first = new AtomicReference<>();
        PresenterLifecycleCoordinator<String, FakePresenter> lifecycle =
                new PresenterLifecycleCoordinator<>(executor, executor,
                        (surface, width, height, generation, id) -> {
                            creations.incrementAndGet();
                            FakePresenter p = new FakePresenter();
                            first.set(p);
                            return p;
                        }, surface -> true, message -> {}, () -> {});
        lifecycle.request("surface-A", 640, 480, null);
        awaitState(lifecycle, PresenterLifecycleCoordinator.State.ACTIVE);

        lifecycle.request("surface-B", 800, 600, null);
        FakePresenter retiring = first.get();
        assertTrue(retiring.closeRequested.await(WAIT_SECONDS, TimeUnit.SECONDS));
        lifecycle.shutdown();
        retiring.finishDestroy();

        assertEquals(PresenterLifecycleCoordinator.State.STOPPED, lifecycle.state());
        assertEquals("replacement must not be created after shutdown", 1, creations.get());
        assertTrue(executor.awaitTermination(WAIT_SECONDS, TimeUnit.SECONDS));
    }
}
