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
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.RadioGroup;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.watea.radio_upnp.R;
import com.watea.radio_upnp.adapter.UiUtils;
import com.watea.radio_upnp.model.Radio;
import com.watea.radio_upnp.model.RadioURL;

import java.io.File;
import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.Locale;
import java.util.function.Supplier;

public abstract class ItemFragment extends MainActivityFragment {
  private static final String LOG_TAG = ItemFragment.class.getSimpleName();
  EditText nameEditText;
  EditText urlEditText;
  EditText webPageEditText;
  UrlWatcher urlWatcher;
  UrlWatcher webPageWatcher;
  private UrlWatcher iconWatcher;
  private RadioGroup iconRadioGroup;
  private Button iconGoButton;
  private ProgressBar iconSearchProgressBar;
  private ImageView iconPreviewImageView;
  @Nullable
  private Bitmap restoredBitmap;

  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    // Restore icon
    if (savedInstanceState != null) {
      try {
        final String file = savedInstanceState.getString(getString(R.string.key_radio_icon_file));
        restoredBitmap = BitmapFactory.decodeFile(file);
      } catch (Exception exception) {
        Log.e(LOG_TAG, "onCreate: internal failure restoring context", exception);
      }
    }
  }

  @Override
  public void onSaveInstanceState(@NonNull Bundle outState) {
    super.onSaveInstanceState(outState);
    // Save icon; may fail
    try {
      final Bitmap icon = getIcon();
      if (icon != null) {
        assert getContext() != null;
        final File file = Radio.storeToFile(getContext(), icon, Integer.toString(hashCode()));
        outState.putString(getString(R.string.key_radio_icon_file), file.getPath());
      }
    } catch (IOException ioException) {
      Log.e(LOG_TAG, "onSaveInstanceState: internal failure", ioException);
    }
  }

  @Override
  public void onPause() {
    flushKeyboard();
    super.onPause();
  }

  @Override
  int getLayout() {
    return R.layout.content_item;
  }

  @Nullable
  Bitmap getIcon() {
    // nameEditText may be null if called before creation
    return (nameEditText == null) ? null : (Bitmap) nameEditText.getTag();
  }

  @Override
  void onCreateView(@NonNull View view, @Nullable ViewGroup container) {
    nameEditText = view.findViewById(R.id.name_edit_text);
    urlEditText = view.findViewById(R.id.url_edit_text);
    final EditText iconEditText = view.findViewById(R.id.icon_edit_text);
    webPageEditText = view.findViewById(R.id.web_page_edit_text);
    iconRadioGroup = view.findViewById(R.id.icon_radio_group);
    iconGoButton = view.findViewById(R.id.icon_go_button);
    iconSearchProgressBar = view.findViewById(R.id.icon_search_progress_bar);
    iconRadioGroup.setOnCheckedChangeListener((group, checkedId) -> {
      // The logo URL field is only for the URL option
      iconEditText.setVisibility((checkedId == R.id.icon_url_radio_button) ? View.VISIBLE : View.GONE);
      updateIconGoButton();
    });
    iconPreviewImageView = view.findViewById(R.id.icon_preview_image_view);
    view.findViewById(R.id.test_stream_button).setOnClickListener(v -> testStream());
    final ActivityResultLauncher<Intent> activityResultLauncher = registerForActivityResult(
      new ActivityResultContracts.StartActivityForResult(),
      result -> {
        final Context context = getContext();
        // Do nothing if we were disposed
        if (context == null) {
          return;
        }
        Bitmap bitmap = null;
        if (result.getResultCode() == Activity.RESULT_OK) {
          try {
            final Intent data = result.getData();
            final Uri uri = (data == null) ? null : data.getData();
            bitmap = (uri == null) ? null : BitmapFactory.decodeStream(context.getContentResolver().openInputStream(uri));
          } catch (Exception exception) {
            Log.d(LOG_TAG, "Error performing icon local search", exception);
          }
        }
        if (bitmap == null) {
          tell(R.string.no_local_icon);
        } else {
          setRadioIcon(bitmap);
        }
      });
    iconGoButton.setOnClickListener(iconView -> {
      if (iconRadioGroup.getCheckedRadioButtonId() == R.id.icon_device_radio_button) {
        activityResultLauncher.launch(new Intent(Intent.ACTION_GET_CONTENT).setType("*/*"));
      } else {
        iconSearch();
      }
    });
    urlWatcher = new UrlWatcher(urlEditText);
    // Default logo option: the station website if any, else the device
    webPageWatcher = new UrlWatcher(webPageEditText) {
      @Override
      void onUrlChange() {
        if (iconRadioGroup.getCheckedRadioButtonId() != R.id.icon_url_radio_button) {
          iconRadioGroup.check((url == null) ? R.id.icon_device_radio_button : R.id.icon_website_radio_button);
        }
        updateIconGoButton();
      }
    };
    iconWatcher = new UrlWatcher(iconEditText) {
      @Override
      void onUrlChange() {
        updateIconGoButton();
      }
    };
    updateIconGoButton();
    // Default icon
    setRadioIcon((restoredBitmap == null) ? MainActivity.getDefaultIcon(requireContext()) : restoredBitmap);
  }

  @Override
  void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater menuInflater) {
    menuInflater.inflate(R.menu.menu_item_modify, menu);
  }

  @Override
  boolean onMenuItemSelected(@NonNull MenuItem item) {
    flushKeyboard();
    if ((item.getItemId() == R.id.action_done) && (urlWatcher.url == null)) {
      tell(R.string.radio_definition_error);
      return true;
    }
    return false;
  }

  @NonNull
  String getRadioName() {
    return nameEditText.getText().toString().toUpperCase(Locale.ROOT);
  }

  void setRadioIcon(@NonNull Bitmap icon) {
    final Bitmap resizedIcon = Radio.normalize(icon);
    // Small preview next to the logo field
    iconPreviewImageView.setImageBitmap(resizedIcon);
    // radioIcon stored as tag
    nameEditText.setTag(resizedIcon);
  }

  private void testStream() {
    flushKeyboard();
    if (!getNetworkProxy().isDeviceOnline()) {
      tell(R.string.no_internet);
    } else if (urlWatcher.url == null) {
      tell(R.string.connection_test_aborted);
    } else {
      // Test content and copy URL to urlEditText
      new UrlTester(urlWatcher.url);
    }
  }

  private void iconSearch() {
    flushKeyboard();
    if (getNetworkProxy().isDeviceOnline()) {
      final boolean isFromIconUrl = (iconRadioGroup.getCheckedRadioButtonId() == R.id.icon_url_radio_button);
      final URL url = isFromIconUrl ? iconWatcher.url : webPageWatcher.url;
      if (url == null) {
        // Shall not happen: GO! is hidden without a valid URL
        Log.e(LOG_TAG, "iconSearch: no URL");
      } else if (isFromIconUrl) {
        new IconSearcher(() -> new RadioURL(url).getBitmap());
      } else {
        new IconSearcher(() -> RadioURL.iconSearch(url));
      }
    } else {
      tell(R.string.no_internet);
    }
  }

  private void showSearchButton(boolean isShowing) {
    iconSearchProgressBar.setVisibility(getVisibleFrom(!isShowing));
    updateIconGoButton();
  }

  // GO! only if the checked option can succeed, and not while searching
  private void updateIconGoButton() {
    final int checkedId = iconRadioGroup.getCheckedRadioButtonId();
    final boolean isPossible = (checkedId == R.id.icon_device_radio_button) ||
      (((checkedId == R.id.icon_website_radio_button) ? webPageWatcher.url : iconWatcher.url) != null);
    final boolean isSearching = (iconSearchProgressBar.getVisibility() == View.VISIBLE);
    iconGoButton.setVisibility(getVisibleFrom(isPossible && !isSearching));
  }

  private void tellWait() {
    flushKeyboard();
    tell(R.string.wait_search);
  }

  // Utility class to listen for URL edition
  class UrlWatcher {
    @Nullable
    URL url;

    private UrlWatcher(@NonNull EditText editText) {
      final int defaultColor = editText.getCurrentTextColor();
      final int errorColor = UiUtils.getThemeAttributeColor(requireContext(), androidx.appcompat.R.attr.colorError);
      editText.addTextChangedListener(new TextWatcher() {
        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {
        }

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {
        }

        @Override
        public void afterTextChanged(Editable s) {
          try {
            url = (s.length() > 0) ? new URL(s.toString()) : null;
          } catch (MalformedURLException malformedURLException) {
            url = null;
          }
          editText.setTextColor((url == null) ? errorColor : defaultColor);
          onUrlChange();
        }
      });
    }

    void onUrlChange() {
    }
  }

  // Abstract class to handle web search
  private abstract class Searcher extends Thread {
    @Override
    public void run() {
      onSearch();
      protectedRunOnUiThread(this::onPostSearch);
    }

    abstract void onSearch();

    abstract void onPostSearch();
  }

  private class IconSearcher extends Searcher {
    @NonNull
    private final Supplier<Bitmap> iconSupplier;
    @Nullable
    private Bitmap icon;

    private IconSearcher(@NonNull Supplier<Bitmap> iconSupplier) {
      super();
      this.iconSupplier = iconSupplier;
      tellWait();
      showSearchButton(false);
      start();
    }

    @Override
    void onSearch() {
      icon = iconSupplier.get();
    }

    @Override
    void onPostSearch() {
      showSearchButton(true);
      if (icon == null) {
        tell(R.string.no_icon_found);
      } else {
        setRadioIcon(icon);
        tell(R.string.icon_updated);
      }
    }
  }

  private class UrlTester extends Searcher {
    @NonNull
    private final URL url;
    @Nullable
    private String streamContent;
    @Nullable
    private String actualUrl;

    private UrlTester(@NonNull URL url) {
      super();
      this.url = url;
      tellWait();
      start();
    }

    @Override
    void onSearch() {
      try (final okhttp3.Response response = new RadioURL(url).getActualOkHttpResponse(RadioURL.USER_AGENT)) {
        streamContent = RadioURL.getStreamContentType(response);
        actualUrl = response.request().url().url().toString();
      } catch (IOException ioException) {
        Log.w(LOG_TAG, "UrlTester: IOException", ioException);
      }
    }

    @Override
    void onPostSearch() {
      if (streamContent == null) {
        tell(R.string.connection_test_failed);
      } else {
        if (actualUrl != null) {
          urlEditText.setText(actualUrl);
        }
        tell(getString(R.string.connection_test_successful, streamContent));
      }
    }
  }
}