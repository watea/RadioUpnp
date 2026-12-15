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

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.MenuProvider;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.Lifecycle;

import com.watea.radio_upnp.model.Radios;
import com.watea.radio_upnp.service.NetworkProxy;

// Upper class for fragments of the main activity
public abstract class MainActivityFragment extends Fragment {
  static final int DEFAULT_RESOURCE = -1;
  @Nullable
  private View view;
  private ViewGroup container;
  private int yScrollPosition;

  static int getVisibleFrom(boolean isVisible) {
    return isVisible ? View.VISIBLE : View.INVISIBLE;
  }

  @Override
  @Nullable
  public View onCreateView(
    @NonNull LayoutInflater inflater,
    @Nullable ViewGroup container,
    @Nullable Bundle savedInstanceState) {
    assert container != null;
    this.container = container;
    if (view == null) {
      onCreateView(view = inflater.inflate(getLayout(), container, false), container);
    }
    assert view != null;
    return view;
  }

  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    requireActivity().addMenuProvider(
      new MenuProvider() {
        @Override
        public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater menuInflater) {
          MainActivityFragment.this.onCreateMenu(menu, menuInflater);
        }

        @Override
        public boolean onMenuItemSelected(@NonNull MenuItem menuItem) {
          if (menuItem.getItemId() == android.R.id.home) {
            onBackPressed();
            return true;
          }
          return MainActivityFragment.this.onMenuItemSelected(menuItem);
        }
      },
      getViewLifecycleOwner(),
      Lifecycle.State.RESUMED);
  }

  @Override
  public void onResume() {
    super.onResume();
    // Restore scroll
    container.setScrollY(yScrollPosition);
    // Decorate
    getMainActivity().onFragmentResume(this);
  }

  @Override
  public void onPause() {
    super.onPause();
    // Store scroll position.
    // Note: not saved InstanceState as not necessary for user experience.
    yScrollPosition = container.getScrollY();
  }

  abstract int getLayout();

  @NonNull
  abstract View.OnClickListener getFloatingActionButtonOnClickListener();

  abstract int getFloatingActionButtonResource();

  // Floating button is only used where no other place fits
  boolean hasFloatingActionButton() {
    return false;
  }

  abstract int getTitle();

  abstract void onCreateView(@NonNull View view, @Nullable ViewGroup container);

  @NonNull
  SharedPreferences getSharedPreferences() {
    return Radios.getAppPreferences(requireContext());
  }

  @NonNull
  View.OnLongClickListener getFloatingActionButtonOnLongClickListener() {
    return v -> false;
  }

  void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater menuInflater) {
  }

  boolean onMenuItemSelected(@NonNull MenuItem item) {
    return false;
  }

  void tell(int message) {
    getMainActivity().tell(message);
  }

  void tell(@NonNull String message) {
    getMainActivity().tell(message);
  }

  @NonNull
  NetworkProxy getNetworkProxy() {
    return getMainActivity().getNetworkProxy();
  }

  @NonNull
  MainActivity getMainActivity() {
    assert getActivity() != null;
    return (MainActivity) getActivity();
  }

  void onBackPressed() {
    assert getActivity() != null;
    getActivity().getOnBackPressedDispatcher().onBackPressed();
  }

  void flushKeyboard() {
    assert getActivity() != null;
    final View focus = getActivity().getCurrentFocus();
    if (focus != null) {
      flushKeyboard(focus);
    }
  }

  void protectedRunOnUiThread(@NonNull Runnable runnable) {
    final Activity activity = getActivity();
    if (activity != null) {
      activity.runOnUiThread(() -> {
        if (isAdded() && (getView() != null)) {
          runnable.run();
        }
      });
    }
  }

  private void flushKeyboard(@NonNull View focus) {
    assert getActivity() != null;
    ((InputMethodManager) getActivity().getSystemService(Context.INPUT_METHOD_SERVICE))
      .hideSoftInputFromWindow(focus.getWindowToken(), 0);
  }

  // Abstract class to handle web search
  abstract class Searcher extends Thread {
    @Override
    public void run() {
      onSearch();
      protectedRunOnUiThread(this::onPostSearch);
    }

    abstract void onSearch();

    abstract void onPostSearch();
  }
}