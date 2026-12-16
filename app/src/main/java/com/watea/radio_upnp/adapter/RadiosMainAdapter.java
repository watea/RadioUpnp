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

package com.watea.radio_upnp.adapter;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.watea.radio_upnp.R;
import com.watea.radio_upnp.model.Radio;
import com.watea.radio_upnp.model.Radios;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

public class RadiosMainAdapter extends RadiosDisplayAdapter<RadiosMainAdapter.ViewHolder> {
  @Nullable
  private RecyclerView attachedRecyclerView;
  @NonNull
  private final CurrentRadioListenerSetter currentRadioListenerSetter;
  @NonNull
  private final BooleanSupplier isTileLayout;
  @Nullable
  private Radio currentRadio;

  public RadiosMainAdapter(
    @NonNull Supplier<List<Radio>> radiosSupplier,
    @NonNull RecyclerView recyclerView,
    @NonNull Listener listener,
    @NonNull CurrentRadioListenerSetter currentRadioListenerSetter,
    @NonNull BooleanSupplier isTileLayout) {
    super(() -> new ArrayList<>(radiosSupplier.get()), R.layout.row_radio, recyclerView, listener);
    this.isTileLayout = isTileLayout;
    this.currentRadioListenerSetter = currentRadioListenerSetter;
    this.currentRadioListenerSetter.setListener(this::onCurrentRadioChange);
  }

  @Override
  @NonNull
  public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
    return new ViewHolder(getView(parent));
  }

  @Override
  public void onDestroy() {
    super.onDestroy();
    currentRadioListenerSetter.setListener(null);
  }

  @Override
  void onRadiosUpdate(@NonNull Runnable indexedUpdate) {
    onRadiosUpdate();
  }

  @Override
  void onRadiosUpdate() {
    if (!Radios.isInit()) {
      return;
    }
    final List<Radio> oldRadios = getRadios();
    setRadios();
    final List<Radio> newRadios = getRadios();
    DiffUtil.calculateDiff(new DiffUtil.Callback() {
      @Override
      public int getOldListSize() {
        return oldRadios.size();
      }

      @Override
      public int getNewListSize() {
        return newRadios.size();
      }

      @Override
      public boolean areItemsTheSame(int oldItemPosition, int newItemPosition) {
        return oldRadios.get(oldItemPosition) == newRadios.get(newItemPosition);
      }

      @Override
      public boolean areContentsTheSame(int oldItemPosition, int newItemPosition) {
        return true;
      }
    }).dispatchUpdatesTo(this);
    onCountChange();
  }

  @Override
  void onRadioChange(@NonNull Radio radio) {
    onRadiosUpdate();
    super.onRadioChange(radio);
  }

  private void onCurrentRadioChange(@Nullable Radio radio) {
    notifyItemChanged();
    currentRadio = radio;
    notifyItemChanged();
  }

  private void notifyItemChanged() {
    if (currentRadio != null) {
      notifyItemChanged(indexOf(currentRadio));
    }
  }

  public interface CurrentRadioListenerSetter {
    void setListener(@Nullable Consumer<Radio> listener);
  }

  public interface Listener extends RadiosDisplayAdapter.Listener {
    boolean onLongClick(@Nullable Uri webPageUri);
  }

  @Override
  public void onAttachedToRecyclerView(@NonNull RecyclerView recyclerView) {
    super.onAttachedToRecyclerView(recyclerView);
    attachedRecyclerView = recyclerView;
  }

  public class ViewHolder extends RadiosDisplayAdapter<?>.ViewHolder {
    private final int backgroundColor;
    private final int currentBackgroundColor;
    private final int textColor;
    @NonNull
    private final Context context;
    // Tile geometry: logo + two lines of name + vertical padding
    private int tileIconSize = 0;

    ViewHolder(@NonNull View itemView) {
      super(itemView, R.id.row_radio_name_text_view);
      // Neutral tiles; the playing radio uses the accent colour
      backgroundColor = getTextViewColor(R.attr.barColor);
      currentBackgroundColor = getTextViewColor(R.attr.appAccent);
      textColor = getTextViewColor(android.R.attr.textColorPrimary);
      radioTextView.setOnLongClickListener(v -> ((Listener) listener).onLongClick(radio.getWebPageUri()));
      context = itemView.getContext();
    }

    @Override
    void setView(@NonNull Radio radio) {
      super.setView(radio);
      final boolean isCurrent = (radio == currentRadio);
      final float density = context.getResources().getDisplayMetrics().density;
      final GradientDrawable background = new GradientDrawable();
      background.setColor(isCurrent ? currentBackgroundColor : backgroundColor);
      background.setCornerRadius(5 * density);
      radioTextView.setBackground(background);
      radioTextView.setTextColor(isCurrent ? Color.WHITE : textColor);
      final boolean isTile = isTileLayout.getAsBoolean();
      final int margin = context.getResources().getDimensionPixelSize(R.dimen.app_horizontal_margin);
      // Tiles fill their grid cell: same gap between tiles in both directions
      int tileWidth = context.getResources().getDimensionPixelSize(R.dimen.tile_size);
      if (isTile && (attachedRecyclerView != null) && (attachedRecyclerView.getLayoutManager() instanceof GridLayoutManager)) {
        final int innerWidth = attachedRecyclerView.getWidth() - attachedRecyclerView.getPaddingStart() - attachedRecyclerView.getPaddingEnd();
        final int spanCount = ((GridLayoutManager) attachedRecyclerView.getLayoutManager()).getSpanCount();
        if (innerWidth > 0) {
          tileWidth = (innerWidth / spanCount) - 2 * margin;
        }
      }
      final int verticalPadding = Math.round((isTile ? 10 : 2) * density);
      final int drawablePadding = Math.round(4 * density);
      radioTextView.setPadding(radioTextView.getPaddingLeft(), verticalPadding, radioTextView.getPaddingRight(), verticalPadding);
      radioTextView.setCompoundDrawablePadding(isTile ? drawablePadding : Math.round(8 * density));
      tileIconSize = Math.round(tileWidth * 0.55f);
      radioTextView.getLayoutParams().width = ViewGroup.LayoutParams.MATCH_PARENT;
      radioTextView.getLayoutParams().height = isTile ?
        // Room for the logo and exactly two lines of name
        (2 * verticalPadding + tileIconSize + drawablePadding + 2 * radioTextView.getLineHeight() + Math.round(2 * density)) :
        context.getResources().getDimensionPixelSize(R.dimen.row_height);
    }

    @Override
    int getIconWidth() {
      return isTileLayout.getAsBoolean() ? tileIconSize : super.getIconWidth();
    }

    @Override
    void setImage(@NonNull BitmapDrawable bitmapDrawable) {
      final boolean isTile = isTileLayout.getAsBoolean();
      radioTextView
        .setCompoundDrawablesRelativeWithIntrinsicBounds(
          isTile ? null : bitmapDrawable,
          isTile ? bitmapDrawable : null,
          null,
          null);
    }

    private int getDominantColor(@NonNull Bitmap bitmap) {
      return Radio.createScaledBitmap(bitmap, 1).getPixel(0, 0);
    }

    private int getTextViewColor(int color) {
      return UiUtils.getThemeAttributeColor(radioTextView.getContext(), color);
    }
  }
}