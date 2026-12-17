package com.maliturbo.bench;

import android.content.Context;
import android.opengl.GLSurfaceView;

/** GLSurfaceView configured for OpenGL ES 2.0. */
public class BenchGLView extends GLSurfaceView {
    public BenchGLView(Context context) {
        super(context);
        setEGLContextClientVersion(2);
        setPreserveEGLContextOnPause(false);
        setFocusable(true);
        setFocusableInTouchMode(true);
    }
}
