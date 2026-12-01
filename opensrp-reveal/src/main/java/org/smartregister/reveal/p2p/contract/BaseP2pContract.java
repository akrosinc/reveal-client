package org.smartregister.reveal.p2p.contract;

/**
 * Shared MVP base contracts for all P2P screens,
 * mirroring Reveal's `BaseContract` architecture.
 */
public interface BaseP2pContract {

    interface BaseView {
        void showToast(String message);
    }

    interface BasePresenter<V extends BaseView> {
        void attachView(V view);

        void detachView();

        void onDestroy();
    }

    interface BaseInteractor {
        void onDestroy();
    }
}
