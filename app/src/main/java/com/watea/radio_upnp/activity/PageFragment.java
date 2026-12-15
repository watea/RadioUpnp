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

import android.os.Bundle;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.watea.radio_upnp.R;
import com.watea.radio_upnp.adapter.UiUtils;

// Hosts a Page: its view, an optional message and action buttons
public class PageFragment extends MainActivityFragment {
  static final String KEY_PAGE_ID = "page_id";
  @Nullable
  private Page page;

  @NonNull
  static PageFragment newInstance(int pageId) {
    final PageFragment pageFragment = new PageFragment();
    final Bundle bundle = new Bundle();
    bundle.putInt(KEY_PAGE_ID, pageId);
    pageFragment.setArguments(bundle);
    return pageFragment;
  }

  int getPageId() {
    final Bundle arguments = getArguments();
    return (arguments == null) ? -1 : arguments.getInt(KEY_PAGE_ID, -1);
  }

  @Nullable
  Page getPage() {
    if (page == null) {
      final Bundle arguments = getArguments();
      page = (arguments == null) ? null : getMainActivity().getPage(arguments.getInt(KEY_PAGE_ID, -1));
    }
    return page;
  }

  @Override
  public void onResume() {
    final Page currentPage = getPage();
    // Restored by Android after the activity was recreated: page content is gone
    if ((currentPage == null) || !currentPage.isShowing) {
      super.onResume();
      // Not while the fragment manager is resuming us
      requireView().post(() -> {
        if (isResumed()) {
          onBackPressed();
        }
      });
      return;
    }
    super.onResume();
    currentPage.onShown();
  }

  @Override
  public void onDestroy() {
    super.onDestroy();
    final Page currentPage = getPage();
    if ((currentPage != null) && isRemoving()) {
      currentPage.isShowing = false;
    }
  }

  @Override
  int getLayout() {
    return R.layout.content_page;
  }

  @NonNull
  @Override
  View.OnClickListener getFloatingActionButtonOnClickListener() {
    return v -> {
    };
  }

  @Override
  int getFloatingActionButtonResource() {
    return DEFAULT_RESOURCE;
  }

  @Override
  int getTitle() {
    final Page currentPage = getPage();
    return (currentPage == null) ? R.string.app_name : currentPage.getTitle();
  }

  @Override
  void onCreateView(@NonNull View view, @Nullable ViewGroup container) {
    final Page currentPage = getPage();
    if (currentPage == null) {
      return;
    }
    final TextView messageTextView = view.findViewById(R.id.page_message);
    if (currentPage.message != 0) {
      messageTextView.setText(currentPage.message);
      messageTextView.setVisibility(View.VISIBLE);
    }
    if (currentPage.view != null) {
      // A view has only one parent
      final ViewGroup parent = (ViewGroup) currentPage.view.getParent();
      if (parent != null) {
        parent.removeView(currentPage.view);
      }
      ((ViewGroup) view.findViewById(R.id.page_content)).addView(currentPage.view);
    }
    final LinearLayout buttons = view.findViewById(R.id.page_buttons);
    final float density = getResources().getDisplayMetrics().density;
    for (final Page.Action action : currentPage.actions) {
      final Button button = new Button(view.getContext());
      button.setText(action.text);
      button.setAllCaps(false);
      button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
      button.setMinWidth(Math.round(96 * density));
      button.setBackgroundResource(action.isPrimary ? R.drawable.page_button_background : R.drawable.page_button_outline);
      button.setTextColor(action.isPrimary ?
        getResources().getColor(R.color.white, null) :
        UiUtils.getThemeAttributeColor(view.getContext(), R.attr.appAccent));
      button.setStateListAnimator(null);
      button.setOnClickListener(v -> {
        currentPage.dismiss();
        action.runnable.run();
      });
      final LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT, Math.round(44 * density));
      layoutParams.setMarginStart(Math.round(5 * density));
      layoutParams.setMarginEnd(Math.round(5 * density));
      buttons.addView(button, layoutParams);
    }
  }
}
