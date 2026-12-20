package org.smartregister.reveal.p2p.contract;

import android.os.Handler;
import android.os.Looper;

import java.lang.ref.WeakReference;

public abstract class AbstractP2pPresenter<V extends BaseP2pContract.BaseView>
        implements BaseP2pContract.BasePresenter<V> {

    public interface ViewAction<V> {
        void run(V view);
    }

    private WeakReference<V> viewRef;
    protected final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Override
    public void attachView(V view) {
        viewRef = new WeakReference<>(view);
    }

    @Override
    public void detachView() {
        if (viewRef != null) {
            viewRef.clear();
            viewRef = null;
        }
    }

    protected V getView() {
        return viewRef != null ? viewRef.get() : null;
    }

    protected void withView(ViewAction<V> action) {
        V v = getView();
        if (v != null) {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                action.run(v);
            } else {
                mainHandler.post(() -> {
                    V view = getView();
                    if (view != null) {
                        action.run(view);
                    }
                });
            }
        }
    }

    @Override
    public void onDestroy() {
        detachView();
    }
}
