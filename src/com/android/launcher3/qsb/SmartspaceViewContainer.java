package com.android.launcher3.qsb;

import static com.android.launcher3.util.Executors.UI_HELPER_EXECUTOR;

import android.appwidget.AppWidgetProviderInfo;
import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout.LayoutParams;
import android.widget.RemoteViews;

import com.android.launcher3.CustomLauncher;
import com.android.launcher3.CustomLauncherModelDelegate;
import com.android.launcher3.R;
import com.android.launcher3.icons.GraphicsUtils;
import com.android.launcher3.util.PluginManagerWrapper;
import com.android.launcher3.views.ActivityContext;
import com.android.launcher3.widget.LauncherAppWidgetHostView;

import com.android.systemui.plugins.BcSmartspaceDataPlugin;
import com.android.systemui.plugins.PluginListener;

import com.google.android.systemui.smartspace.BcSmartspaceDataProvider;
import com.google.android.systemui.smartspace.BcSmartspaceView;

/** Hosts the Smartspace view on the workspace, as a {@link SmartspaceCustomWidget}. */
public class SmartspaceViewContainer extends LauncherAppWidgetHostView
        implements PluginListener<BcSmartspaceDataPlugin> {

    public BcSmartspaceView mView;
    private final BcSmartspaceDataProvider mPlugin;

    public SmartspaceViewContainer(Context context) {
        super(context);

        mView = (BcSmartspaceView) inflate(context, R.layout.smartspace_enhanced2, null);
        // Attaching makes binder calls the view refuses to run on the main thread.
        mView.setBgHandler(UI_HELPER_EXECUTOR.getHandler());
        // onFinishInflate only sets this on the adapter it uses to pre-inflate a card.
        mView.setUiSurface(BcSmartspaceDataPlugin.UI_SURFACE_HOME_SCREEN);
        mView.setPrimaryTextColor(GraphicsUtils.getAttrColor(context, R.attr.workspaceTextColor));
        LayoutParams layoutParams = new LayoutParams(LayoutParams.MATCH_PARENT,
                LayoutParams.WRAP_CONTENT);
        layoutParams.gravity = Gravity.CENTER_VERTICAL;
        layoutParams.setMarginStart(getResources()
                .getDimensionPixelSize(R.dimen.enhanced_smartspace_margin_start_launcher));
        addView(mView, layoutParams);

        // Smartspace is an in-process transparent view, not a card widget with rounded corners.
        // Prevent host view outline clipping and child clipping.
        setClipToOutline(false);
        setClipChildren(false);
        setClipToPadding(false);
        mView.setClipChildren(false);
        mView.setClipToPadding(false);

        View indicator = mView.mPagerDotsWithArrows != null
                ? mView.mPagerDotsWithArrows
                : mView.mPagerDots;
        if (indicator == null) {
            indicator = mView.findViewById(R.id.smartspace_page_indicator);
        }
        if (indicator != null && indicator.getLayoutParams() instanceof LayoutParams) {
            LayoutParams indicatorLp = (LayoutParams) indicator.getLayoutParams();
            indicatorLp.bottomMargin = getResources().getDimensionPixelSize(
                    R.dimen.enhanced_smartspace_margin_bottom_indicator);
            indicator.setLayoutParams(indicatorLp);
        }

        // The preview renderer inflates the workspace outside of Launcher, so there is nothing to
        // feed targets or the unlock animation; the view still draws its default date card.
        Context activityContext = ActivityContext.lookupContext(context);
        if (activityContext instanceof CustomLauncher launcher) {
            mPlugin = launcher.getSmartspacePlugin();
            launcher.getLauncherUnlockAnimationController().setSmartspaceView(mView);

            CustomLauncherModelDelegate delegate =
                    (CustomLauncherModelDelegate) launcher.getModel().getModelDelegate();
            mPlugin.setEventDispatcher(event -> delegate.notifySmartspaceEvent(event));
        } else {
            mPlugin = new BcSmartspaceDataProvider();
        }
        mView.registerDataProvider(mPlugin);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN && mView.mAdapter.getItemCount() > 1) {
            // The host only auto-claims scrollable widgets, and that check knows AdapterView alone.
            getParent().requestDisallowInterceptTouchEvent(true);
        }
        return super.onInterceptTouchEvent(ev);
    }

    @Override
    public boolean onLongClick(View view) {
        // Fixed part of the home screen, not a widget the user placed; the switch hides it instead.
        return false;
    }

    @Override
    public void onPluginConnected(BcSmartspaceDataPlugin plugin, Context context) {
        mView.registerDataProvider(plugin);
    }

    @Override
    public void onPluginDisconnected(BcSmartspaceDataPlugin plugin) {
        mView.registerDataProvider(mPlugin);
    }

    @Override
    public void setClipToOutline(boolean clipToOutline) {
        // Smartspace is a transparent workspace component, not a card widget.
        // Never clip to the widget host outline or rounded corner enforcement outline.
        super.setClipToOutline(false);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        // BaseLauncherAppWidgetHostView.onLayout calls enforceRoundedCorners() which sets
        // a rounded rectangle outline on the view. Ensure outline clipping is disabled and
        // the outline provider is cleared so indicators at the bottom left are never clipped.
        setOutlineProvider(null);
        super.setClipToOutline(false);
    }

    @Override
    public void updateAppWidget(RemoteViews remoteViews) {
        // In-process custom view; ignore AppWidgetHostView error/empty resets.
    }

    @Override
    public void setUpdatesDeferred(boolean deferred) {
        // Do not defer or replay child-change updates for in-process Smartspace.
    }

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        PluginManagerWrapper.INSTANCE.get(getContext())
                .addPluginListener(this, BcSmartspaceDataPlugin.class);
    }

    @Override
    public void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        PluginManagerWrapper.INSTANCE.get(getContext()).removePluginListener(this);
    }
}
