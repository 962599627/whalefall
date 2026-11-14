package com.whalefall.movie;

import android.view.View;
import java.util.List;

/**
 * 1.9.429：TV/遥控焦点图统一构建器。
 *
 * <p>替代散落各处的 onKeyListener / dispatchKeyEvent 抢焦点补丁：渲染完成后按「行」结构
 * 一次性生成 left/right 与上下跨行关系，焦点去向只由这张图决定。
 */
final class FocusMap {
 private FocusMap() {}

 /** 行内左右互连（不动上下），返回该行可聚焦元素。 */
 static java.util.List<View> wireRow(List<? extends View> row) {
 java.util.List<View> cells = new java.util.ArrayList<>();
 if (row == null) return cells;
 for (View v : row) {
 if (v != null && v.isFocusable()) {
 if (v.getId() == View.NO_ID) v.setId(View.generateViewId());
 cells.add(v);
 }
 }
 for (int i = 0; i < cells.size(); i++) {
 if (i > 0) cells.get(i).setNextFocusLeftId(cells.get(i - 1).getId());
 if (i + 1 < cells.size()) cells.get(i).setNextFocusRightId(cells.get(i + 1).getId());
 }
 return cells;
 }

 /** 上一行 ↓ → 下一行同列；下一行 ↑ → 上一行同列。 */
 static void linkDown(List<? extends View> upper, List<? extends View> lower) {
 if (upper == null || lower == null || upper.isEmpty() || lower.isEmpty()) return;
 for (int i = 0; i < lower.size(); i++) {
 View low = lower.get(i);
 View up = upper.get(Math.min(i, upper.size() - 1));
 if (up.getId() == View.NO_ID) up.setId(View.generateViewId());
 low.setNextFocusUpId(up.getId());
 up.setNextFocusDownId(low.getId());
 }
 }

 /** 整块行结构：行内左右 + 相邻行上下。 */
 static void wireRows(List<java.util.List<View>> rows) {
 if (rows == null) return;
 java.util.List<java.util.List<View>> wired = new java.util.ArrayList<>();
 for (java.util.List<View> row : rows) wired.add(wireRow(row));
 for (int i = 1; i < wired.size(); i++) linkDown(wired.get(i - 1), wired.get(i));
 }
}
