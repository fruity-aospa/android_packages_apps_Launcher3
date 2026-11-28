package com.android.launcher3.qsb;

import static com.android.launcher3.util.Executors.MAIN_EXECUTOR;

import android.animation.AnimatorSet;
import android.animation.ValueAnimator;
import android.graphics.Rect;
import com.android.app.animation.Interpolators;
import com.android.launcher3.CellLayout;
import com.android.launcher3.Launcher;
import com.android.launcher3.Workspace;
import com.android.quickstep.SystemUiProxy;
import com.android.quickstep.util.WorkspaceUnlockAnim;
import com.android.systemui.shared.system.smartspace.ILauncherUnlockAnimationController;
import com.android.systemui.shared.system.smartspace.SmartspaceState;
import com.google.android.systemui.smartspace.BcSmartspaceView;

public final class LauncherUnlockAnimationController extends ILauncherUnlockAnimationController.Stub {

    private final Launcher mLauncher;
    private BcSmartspaceView mSmartspaceView;
    private final SmartspaceState mSmartspaceState = new SmartspaceState();
    private final Rect mLauncherSmartspaceBounds = new Rect();
    private final Rect mLockscreenSmartspaceBounds = new Rect();

    private AnimatorSet mUnlockAnimatorSet;
    private final ValueAnimator mSmartspaceAnimator;
    private final ValueAnimator mWorkspaceAnimator;
    private final WorkspaceUnlockAnim mWorkspaceUnlockAnim;
    private boolean mShouldAnimateSmartspace;

    public LauncherUnlockAnimationController(Launcher launcher) {
        mLauncher = launcher;

        mSmartspaceAnimator = ValueAnimator.ofFloat(0.0f, 1.0f);
        mSmartspaceAnimator.setInterpolator(Interpolators.EMPHASIZED);
        mSmartspaceAnimator.addUpdateListener(animation -> setSmartspaceProgressToLauncherPosition(
                (Float) animation.getAnimatedValue()));

        mWorkspaceUnlockAnim = new WorkspaceUnlockAnim(launcher);
        mWorkspaceAnimator = ValueAnimator.ofFloat(0.0f, 1.0f);
        mWorkspaceAnimator.setInterpolator(Interpolators.EMPHASIZED_DECELERATE);
        mWorkspaceAnimator.addUpdateListener(animation -> mWorkspaceUnlockAnim.setUnlockAmount(
                (Float) animation.getAnimatedValue(), false));
    }

    public void setSmartspaceView(BcSmartspaceView view) {
        mSmartspaceView = view;
        updateSmartspaceState();
    }

    private void setSmartspaceProgressToLauncherPosition(float f) {
        if (mSmartspaceView != null) {
            mSmartspaceView.setTranslationX(
                (mLockscreenSmartspaceBounds.left - mLauncherSmartspaceBounds.left) * (1.0f - f));
            mSmartspaceView.setTranslationY(
                (mLockscreenSmartspaceBounds.top - mLauncherSmartspaceBounds.top) * (1.0f - f));
        }
    }

    @Override
    public void prepareForUnlock(boolean animateSmartspace, Rect lockscreenSmartspaceBounds,
            int selectedPage) {
        MAIN_EXECUTOR.execute(() -> {
            mShouldAnimateSmartspace = animateSmartspace;
            mLockscreenSmartspaceBounds.set(lockscreenSmartspaceBounds);

            mWorkspaceUnlockAnim.prepareForUnlock();

            if (mSmartspaceView == null) {
                return;
            }
            mSmartspaceView.getBoundsOnScreen(mLauncherSmartspaceBounds);
            mLauncherSmartspaceBounds.offset(0, mSmartspaceView.getCurrentCardTopPadding());
            setSmartspaceProgressToLauncherPosition(animateSmartspace ? 0f : 1f);
            setSmartspaceSelectedPage(selectedPage);

            Workspace<?> workspace = mLauncher.getWorkspace();
            CellLayout currentPage = workspace.getScreenWithId(
                    workspace.getScreenIdForPageIndex(workspace.getCurrentPage()));
            if (currentPage != null) {
                currentPage.getShortcutsAndWidgets().setClipChildren(!animateSmartspace);
            }
        });
    }

    @Override
    public void setUnlockAmount(float amount, boolean forceIfAnimating) {
        MAIN_EXECUTOR.execute(() -> {
            if (mUnlockAnimatorSet == null || !mUnlockAnimatorSet.isStarted() || forceIfAnimating) {
                mWorkspaceUnlockAnim.setUnlockAmount(amount, false);
                setSmartspaceProgressToLauncherPosition(amount);
                if (amount >= 1f) {
                    restoreWorkspaceClipChildren();
                }
            }
        });
    }

    private void restoreWorkspaceClipChildren() {
        Workspace<?> workspace = mLauncher.getWorkspace();
        CellLayout currentPage = workspace.getScreenWithId(
                workspace.getScreenIdForPageIndex(workspace.getCurrentPage()));
        if (currentPage != null) {
            currentPage.getShortcutsAndWidgets().setClipChildren(true);
        }
    }

    @Override
    public void playUnlockAnimation(boolean unlocked, long duration, long startDelay) {
        MAIN_EXECUTOR.post(() -> {
            if (mUnlockAnimatorSet != null && mUnlockAnimatorSet.isStarted()) {
                mUnlockAnimatorSet.cancel();
            }

            mWorkspaceAnimator.setStartDelay(startDelay);
            mWorkspaceAnimator.setDuration(duration);

            mUnlockAnimatorSet = new AnimatorSet();
            AnimatorSet.Builder builder = mUnlockAnimatorSet.play(mWorkspaceAnimator);

            if (mSmartspaceView != null && mShouldAnimateSmartspace) {
                mSmartspaceAnimator.setDuration(startDelay + duration);
                builder.with(mSmartspaceAnimator);
            }

            mUnlockAnimatorSet.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(android.animation.Animator animation) {
                    restoreWorkspaceClipChildren();
                }

                @Override
                public void onAnimationCancel(android.animation.Animator animation) {
                    restoreWorkspaceClipChildren();
                }
            });
            mUnlockAnimatorSet.start();
        });
    }

    @Override
    public void setSmartspaceSelectedPage(int selectedPage) {
        if (mSmartspaceView != null) {
            mSmartspaceView.post(() -> mSmartspaceView.setSelectedPage(selectedPage));
        }
    }

    @Override
    public void setSmartspaceVisibility(int visibility) {
        if (mSmartspaceView != null) {
            mSmartspaceView.post(() -> mSmartspaceView.setVisibility(visibility));
        }
    }

    @Override
    public void dispatchSmartspaceStateToSysui() {
        MAIN_EXECUTOR.execute(() -> {
            if (mSmartspaceView != null) {
                SystemUiProxy.INSTANCE.get(mLauncher)
                        .notifySysuiSmartspaceStateUpdated(mSmartspaceState);
            }
        });
    }

    public final void updateSmartspaceState() {
        if (mSmartspaceView == null) {
            return;
        }
        Rect bounds = new Rect();
        mSmartspaceView.getBoundsOnScreen(bounds);
        boolean visible = !mLauncher.getWorkspace().isOverlayShown()
                && mLauncher.getWorkspace().getDestinationPage() == 0
                && !bounds.isEmpty();
        int selectedPage = mSmartspaceView.getSelectedPage();
        if (mSmartspaceState.getVisibleOnScreen() != visible
                || mSmartspaceState.getSelectedPage() != selectedPage
                || !mSmartspaceState.getBoundsOnScreen().equals(bounds)) {
            mSmartspaceState.setBoundsOnScreen(bounds);
            mSmartspaceState.setSelectedPage(selectedPage);
            mSmartspaceState.setVisibleOnScreen(visible);
            dispatchSmartspaceStateToSysui();
        }
    }
}
