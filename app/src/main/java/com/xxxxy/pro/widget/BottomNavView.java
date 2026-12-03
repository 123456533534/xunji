package com.xxxxy.pro.widget;

import android.content.Context;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;

import com.xxxxy.pro.R;

/**
 * 全局胶囊底部导航：仅「位置」一个 Tab 的选中态与点击分发。
 *
 * <p>收藏入口改为首页路线栏「打开收藏」的 BottomSheet，设置入口保留在左上角侧边菜单，
 * 因此底部只留位置 Tab；不取代现有 DrawerLayout 抽屉。</p>
 */
public class BottomNavView extends LinearLayout {

    /** Tab 点击回调；未设置时走 {@link NavRouter#open(Context, String)} 默认跳转。 */
    public interface OnTabClickListener {
        void onTabClick(String tabKey);
    }

    private static final String[] TAB_KEYS = {
            NavConstants.TAB_LOCATION
    };

    private final View[] tabItems = new View[TAB_KEYS.length];
    private final ImageView[] tabIcons = new ImageView[TAB_KEYS.length];
    private final TextView[] tabLabels = new TextView[TAB_KEYS.length];

    private String currentTab = NavConstants.TAB_LOCATION;
    private OnTabClickListener tabClickListener = null;

    public BottomNavView(Context context) {
        super(context);
        bindViews();
    }

    public BottomNavView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        bindViews();
    }

    public BottomNavView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        bindViews();
    }

    /** inflate 布局、绑定位置 Tab 的图标/文字与点击事件。 */
    private void bindViews() {
        setOrientation(LinearLayout.HORIZONTAL);
        LayoutInflater.from(getContext()).inflate(R.layout.bottom_nav_view, this, true);

        int[] itemIds = {R.id.nav_location};
        int[] iconIds = {R.id.nav_location_icon};
        int[] labelIds = {R.id.nav_location_label};

        for (int i = 0; i < TAB_KEYS.length; i++) {
            tabItems[i] = findViewById(itemIds[i]);
            tabIcons[i] = findViewById(iconIds[i]);
            tabLabels[i] = findViewById(labelIds[i]);

            final String tabKey = TAB_KEYS[i];
            if (tabItems[i] != null) {
                tabItems[i].setOnClickListener(v -> onTabClick(tabKey));
            }
        }

        setContentDescription("底部导航");
        setSelectedTab(currentTab);
    }

    /**
     * 切换选中态。ViewGroup 的 selected 状态不一定传播到子 View，
     * 因此这里对容器/图标/文字逐一设置，保证 color selector 生效。
     *
     * @param tabKey {@link NavConstants} 中的 Tab 常量
     */
    public void setSelectedTab(String tabKey) {
        String requested = NavConstants.isKnownTab(tabKey) ? tabKey : NavConstants.TAB_LOCATION;
        // 请求的 Tab 已从底栏移除时（历史页/设置页仍按旧常量调用），高亮回落到位置 Tab；
        // currentTab 仍保留请求值，保证在这些页里点「位置」能正常回主界面。
        String highlight = NavConstants.TAB_LOCATION;
        for (String k : TAB_KEYS) {
            if (k.equals(requested)) {
                highlight = k;
                break;
            }
        }
        currentTab = requested;

        for (int i = 0; i < TAB_KEYS.length; i++) {
            boolean selected = TAB_KEYS[i].equals(highlight);
            if (tabItems[i] != null) {
                tabItems[i].setSelected(selected);
            }
            if (tabIcons[i] != null) {
                tabIcons[i].setSelected(selected);
            }
            if (tabLabels[i] != null) {
                tabLabels[i].setSelected(selected);
            }
        }
    }

    /** @return 当前选中的 Tab。 */
    public String getSelectedTab() {
        return currentTab;
    }

    /** 设置点击回调；为 null 时走默认路由。 */
    public void setOnTabClickListener(OnTabClickListener listener) {
        this.tabClickListener = listener;
    }

    /** 点击当前 Tab 不跳转；其他 Tab 交给回调或默认路由。 */
    private void onTabClick(String tabKey) {
        if (tabKey.equals(currentTab)) {
            return;
        }

        setSelectedTab(tabKey);
        if (tabClickListener != null) {
            tabClickListener.onTabClick(tabKey);
        } else {
            NavRouter.open(getContext(), tabKey);
        }
    }
}
