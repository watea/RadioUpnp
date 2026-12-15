/*
 * Copyright (c) 2018-2026. Stephane Treuchot
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights to
 * use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies
 * of the Software, and to permit persons to whom the Software is furnished to
 * do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
 * EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES
 * OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND
 * NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT
 * HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
 * WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING
 * FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR
 * OTHER DEALINGS IN THE SOFTWARE.
 */

package com.watea.radio_upnp.activity;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.BitmapDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.content.res.ColorStateList;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.core.view.MenuItemCompat;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.watea.radio_upnp.BuildConfig;
import com.watea.radio_upnp.R;
import com.watea.radio_upnp.adapter.UiUtils;
import com.watea.radio_upnp.adapter.RadiosMainAdapter;
import com.watea.radio_upnp.cast.CastManager;
import com.watea.radio_upnp.model.Radio;
import com.watea.radio_upnp.model.Radios;

public class MainFragment extends MainActivityFragment {
  private final RadiosMainAdapter.Listener radiosMainAdapterListener = new RadiosMainAdapter.Listener() {
    @Override
    public void onClick(@NonNull Radio radio) {
      if (getNetworkProxy().isDeviceOnline()) {
        getMainActivity().getPlayerController().startReading(radio);
        radioLongPressUserHint.show();
      } else {
        tell(R.string.no_internet);
      }
    }

    @Override
    public void onCountChange(boolean isEmpty) {
      defaultFrameLayout.setVisibility(getVisibleFrom(isEmpty));
    }

    @Override
    public boolean onLongClick(@Nullable Uri webPageUri) {
      if (webPageUri == null) {
        tell(R.string.no_web_page);
      } else {
        assert getActivity() != null;
        getActivity().startActivity(new Intent(Intent.ACTION_VIEW, webPageUri));
      }
      return true;
    }
  };
  private FrameLayout defaultFrameLayout;
  private MenuItem upnpMenuItem;
  private MenuItem preferredMenuItem;
  private UserHint radioLongPressUserHint;
  private UserHint dlnaEnableUserHint;
  private UserHint preferredRadiosUserHint;
  @Nullable
  private RadiosMainAdapter radiosMainAdapter;
  private RecyclerView radiosRecyclerView;

  @Override
  public void onResume() {
    super.onResume();
    assert getActivity() != null;
    // Force column count
    onConfigurationChanged(getActivity().getResources().getConfiguration());
    // Layout (tile/row) may have changed in the Settings page
    if (radiosRecyclerView != null) {
      setLayoutManager();
    }
  }

  @Override
  public void onDestroy() {
    super.onDestroy();
    if (radiosMainAdapter != null) {
      radiosMainAdapter.onDestroy();
    }
  }

  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    if (savedInstanceState != null) {
      Radios.setInstance(requireContext(), getMainActivity().getLoadingAlertDialog());
      Radios.setPreferred(savedInstanceState.getBoolean(getString(R.string.key_preferred_radios)));
    }
  }

  @Override
  public void onSaveInstanceState(@NonNull Bundle outState) {
    super.onSaveInstanceState(outState);
    outState.putBoolean(getString(R.string.key_preferred_radios), Radios.isPreferred());
  }

  @Override
  int getLayout() {
    return R.layout.content_main;
  }

  @Override
  @NonNull
  View.OnClickListener getFloatingActionButtonOnClickListener() {
    return v -> lanTest(() -> {
      getMainActivity().getUpnpController().showDialog();
      dlnaEnableUserHint.show();
    });
  }

  @Override
  @NonNull
  View.OnLongClickListener getFloatingActionButtonOnLongClickListener() {
    return v -> {
      lanTest(() -> getMainActivity().getUpnpController().showDialog());
      return true;
    };
  }

  @Override
  int getFloatingActionButtonResource() {
    return R.drawable.ic_cast_warm_24dp;
  }

  @Override
  int getTitle() {
    return R.string.title_main;
  }

  @Override
  void onCreateView(@NonNull View view, @Nullable ViewGroup container) {
    radiosRecyclerView = view.findViewById(R.id.radios_recycler_view);
    setLayoutManager();
    defaultFrameLayout = view.findViewById(R.id.default_frame_layout);
    // Adapter
    radiosMainAdapter = new RadiosMainAdapter(
      Radios.getInstance()::getActuallySelectedRadios,
      radiosRecyclerView,
      radiosMainAdapterListener,
      getMainActivity().getPlayerController(),
      getMainActivity()::isTileLayout);
    // Build alert dialogs
    radioLongPressUserHint = new UserHint(getMainActivity(), R.string.key_radio_long_press_got_it, R.string.radio_long_press, 2);
    dlnaEnableUserHint = new UserHint(getMainActivity(), R.string.key_dlna_enable_got_it, R.string.dlna_enable);
    preferredRadiosUserHint = new UserHint(getMainActivity(), R.string.key_preferred_radios_got_it, R.string.preferred_radios);
  }

  @SuppressLint("NotifyDataSetChanged")
  void setLayoutManager() {
    final int tileSize = getResources().getDimensionPixelSize(R.dimen.tile_size);
    final int margin = getResources().getDimensionPixelSize(R.dimen.app_horizontal_margin);
    radiosRecyclerView.setPadding(margin, margin, margin, margin);
    radiosRecyclerView.setLayoutManager(getMainActivity().isTileLayout() ?
      new VarColumnGridLayoutManager(getContext(), tileSize) :
      new LinearLayoutManager(getContext(), LinearLayoutManager.VERTICAL, false));
    if (radiosMainAdapter != null) {
      radiosMainAdapter.notifyDataSetChanged();
    }
  }

  @Override
  void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater menuInflater) {
    menuInflater.inflate(R.menu.menu_main, menu);
    upnpMenuItem = menu.findItem(R.id.action_upnp);
    upnpMenuItem.setVisible(false);
    preferredMenuItem = menu.findItem(R.id.action_preferred);
    setPreferredMenuItem();
    // Set listener
    getMainActivity().getUpnpController().setIconConsumer(bitmap -> {
      if ((upnpMenuItem != null) && isAdded()) {
        upnpMenuItem.setVisible((bitmap != null));
        if (bitmap != null) {
          upnpMenuItem.setIcon(new BitmapDrawable(getResources(), bitmap));
        }
      }
    });
    final MenuItem castItem = menu.findItem(R.id.action_cast);
    if (castItem != null) {
      if (BuildConfig.HAS_CAST) {
        CastManager.mediaRouteActionProviderSetRouteSelector(requireContext(), castItem);
      } else {
        castItem.setVisible(false);
      }
    }
  }

  @Override
  boolean onMenuItemSelected(@NonNull MenuItem item) {
    final int id = item.getItemId();
    if (id == R.id.action_preferred) {
      Radios.setPreferred(!Radios.isPreferred());
      setPreferredMenuItem();
      preferredRadiosUserHint.show();
      return true;
    } else if (id == R.id.action_upnp) {
      getMainActivity().getUpnpController().resetSelectedDevice();
      tell(R.string.no_dlna_selection);
      return true;
    }
    return false;
  }

  private void lanTest(@NonNull Runnable runnable) {
    if (getNetworkProxy().isOnLan()) {
      runnable.run();
    } else {
      tell(R.string.lan_required);
    }
  }

  private void setPreferredMenuItem() {
    // Filled heart while showing favorites only; title is the long-press tooltip
    final boolean isPreferred = Radios.isPreferred();
    // Filled heart; accent colour while only favorites are shown
    MenuItemCompat.setIconTintList(preferredMenuItem, ColorStateList.valueOf(
      UiUtils.getThemeAttributeColor(requireContext(), isPreferred ? R.attr.appAccent : R.attr.barForeground)));
    preferredMenuItem.setTitle(isPreferred ? R.string.action_show_all : R.string.action_show_favorites);
  }

  private static class VarColumnGridLayoutManager extends GridLayoutManager {
    private final int itemWidth;

    VarColumnGridLayoutManager(Context context, int itemWidth) {
      // Dummy size
      super(context, 1);
      this.itemWidth = itemWidth;
    }

    @Override
    public void onLayoutChildren(RecyclerView.Recycler recycler, RecyclerView.State state) {
      setSpanCount(Math.max(1, getWidth() / itemWidth));
      super.onLayoutChildren(recycler, state);
    }
  }
}