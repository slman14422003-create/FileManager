package com.fileman.app;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;

import androidx.appcompat.widget.AppCompatEditText;

/** The search box of the file list. Its row (box + Cancel) shows and hides together with it, so callers keep one view. */
public class SearchField extends AppCompatEditText {
    public SearchField(Context c) {
        super(c);
    }

    public SearchField(Context c, AttributeSet a) {
        super(c, a);
    }

    public SearchField(Context c, AttributeSet a, int s) {
        super(c, a, s);
    }

    @Override
    public void setVisibility(int v) {
        super.setVisibility(v);
        if (getParent() instanceof View) {
            View p = (View) getParent();
            if (p.getId() == R.id.searchRow) p.setVisibility(v);
        }
    }
}
