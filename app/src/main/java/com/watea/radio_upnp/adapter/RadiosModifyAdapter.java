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

import android.graphics.Canvas;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;

import androidx.annotation.NonNull;
import androidx.core.widget.NestedScrollView;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;

import com.watea.radio_upnp.R;
import com.watea.radio_upnp.model.Radio;
import com.watea.radio_upnp.model.Radios;

import java.util.function.ObjIntConsumer;

public class RadiosModifyAdapter extends RadiosDisplayAdapter<RadiosModifyAdapter.ViewHolder> {
  @NonNull
  private final NestedScrollView nestedScrollView;
  @NonNull
  private final Runnable onMove;
  @NonNull
  private final ObjIntConsumer<Radio> onRemove;

  public RadiosModifyAdapter(
    @NonNull RecyclerView recyclerView,
    @NonNull Listener listener,
    @NonNull NestedScrollView nestedScrollView,
    @NonNull Runnable onMove,
    @NonNull ObjIntConsumer<Radio> onRemove) {
    super(Radios::getInstance, R.layout.row_modify_radio, recyclerView, listener);
    this.nestedScrollView = nestedScrollView;
    this.onMove = onMove;
    this.onRemove = onRemove;
    // RecyclerView shall be defined for Adapter
    new ItemTouchHelper(new RadioItemTouchHelperCallback()).attachToRecyclerView(recyclerView);
  }

  @Override
  @NonNull
  public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
    return new ViewHolder(getView(parent));
  }

  public class ViewHolder extends RadiosDisplayAdapter<?>.ViewHolder {
    @NonNull
    private final ImageButton preferredImageButton;

    ViewHolder(@NonNull View itemView) {
      super(itemView, R.id.row_modify_radio_text_view);
      preferredImageButton = itemView.findViewById(R.id.row_radio_preferred_image_button);
      preferredImageButton.setOnClickListener(v -> ((Radios) getRadios()).setPreferred(radio, !radio.isPreferred()));
    }

    @Override
    void setView(@NonNull Radio radio) {
      super.setView(radio);
      preferredImageButton.setImageResource(UiUtils.getStarResource(this.radio.isPreferred()));
    }
  }

  private class RadioItemTouchHelperCallback extends ItemTouchHelper.Callback {
    private static final int DRAG_FLAGS = ItemTouchHelper.UP | ItemTouchHelper.DOWN;
    private static final int IDLE_FLAGS = ItemTouchHelper.START | ItemTouchHelper.END;
    private boolean isMoved;

    @Override
    public void clearView(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder) {
      super.clearView(recyclerView, viewHolder);
      // Write once, after drag gesture is fully complete
      if (isMoved) {
        isMoved = false;
        ((Radios) getRadios()).write();
      }
    }

    @Override
    public int getMovementFlags(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder) {
      return makeMovementFlags(DRAG_FLAGS, IDLE_FLAGS);
    }

    @Override
    public boolean onMove(
      @NonNull RecyclerView recyclerView,
      @NonNull RecyclerView.ViewHolder viewHolder,
      @NonNull RecyclerView.ViewHolder targetViewHolder) {
      onMove.run();
      if (((Radios) getRadios()).swap(viewHolder.getAbsoluteAdapterPosition(), targetViewHolder.getAbsoluteAdapterPosition())) {
        isMoved = true;
        return true;
      }
      return false;
    }

    @Override
    public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
      final int index = viewHolder.getAbsoluteAdapterPosition();
      onRemove.accept(((Radios) getRadios()).remove(index), index);
    }

    @Override
    public void onChildDraw(
      @NonNull Canvas c,
      @NonNull RecyclerView recyclerView,
      @NonNull RecyclerView.ViewHolder viewHolder,
      float dX,
      float dY,
      int actionState,
      boolean isCurrentlyActive) {
      super.onChildDraw(c, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive);
      if (actionState == ItemTouchHelper.ACTION_STATE_DRAG) {
        final Rect visible = new Rect();
        nestedScrollView.getGlobalVisibleRect(visible);
        final View itemView = viewHolder.itemView;
        final int[] location = new int[2];
        itemView.getLocationInWindow(location);
        final int itemHeight = itemView.getHeight();
        final int step = itemHeight / 6;
        if ((dY < 0) && (location[1] < visible.top + itemHeight)) {
          nestedScrollView.smoothScrollBy(0, -step);
        } else if ((dY > 0) && (location[1] + itemHeight > visible.bottom - nestedScrollView.getPaddingBottom() - itemHeight)) {
          nestedScrollView.smoothScrollBy(0, step);
        }
      }
    }
  }
}