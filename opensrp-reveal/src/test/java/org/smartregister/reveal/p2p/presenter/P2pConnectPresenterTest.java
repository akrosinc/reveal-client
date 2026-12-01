package org.smartregister.reveal.p2p.presenter;

import android.app.Application;
import android.content.Context;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.smartregister.reveal.p2p.contract.P2pConnectContract;
import org.smartregister.reveal.p2p.ui.ConnectActivity;
import org.smartregister.reveal.p2p.util.QrUtil;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, application = Application.class)
public class P2pConnectPresenterTest {

    private P2pConnectContract.Interactor interactor;
    private P2pConnectContract.View view;
    private P2pConnectPresenter presenter;
    private Context context;

    @Before
    public void setUp() {
        interactor = mock(P2pConnectContract.Interactor.class);
        view = mock(P2pConnectContract.View.class);
        context = mock(Context.class);
        presenter = new P2pConnectPresenter(interactor);
        presenter.attachView(view);
    }

    @Test
    public void onQrScanned_btJoinRejectsHotspotQr() {
        presenter.startMode(context, ConnectActivity.BT_JOIN);
        String hotspotQr = QrUtil.hotspotPayload("DIRECT-XY", "pass1234", 8988);

        presenter.onQrScanned(context, hotspotQr);

        verify(view).showToast("This is a Wi-Fi Hotspot QR. Please use Wi-Fi Hotspot → Scan.");
        verify(view).finishScreen();
        verify(interactor, never()).joinHotspot(any(), any(), any(), anyInt(), any(), any());
        verify(interactor, never()).joinBluetooth(any(), any(), any(), any(), any(), any());
    }

    @Test
    public void onQrScanned_hotspotJoinRejectsBluetoothQr() {
        presenter.startMode(context, ConnectActivity.HOTSPOT_JOIN);
        String btQr = QrUtil.btPayload("Pixel-Host", "00001101-0000-1000-8000-00805f9b34fb");

        presenter.onQrScanned(context, btQr);

        verify(view).showToast("This is a Bluetooth QR. Please use Bluetooth → Scan.");
        verify(view).finishScreen();
        verify(interactor, never()).joinBluetooth(any(), any(), any(), any(), any(), any());
        verify(interactor, never()).joinHotspot(any(), any(), any(), anyInt(), any(), any());
    }

    @Test
    public void onQrScanned_hotspotJoinConnectsOnHotspotQr() {
        presenter.startMode(context, ConnectActivity.HOTSPOT_JOIN);
        String hotspotQr = QrUtil.hotspotPayload("DIRECT-XY", "pass1234", 8988);

        presenter.onQrScanned(context, hotspotQr);

        verify(interactor).joinHotspot(eq(context), eq("DIRECT-XY"), eq("pass1234"), eq(8988), any(), any());
    }

    @Test
    public void onQrScanned_btJoinConnectsOnBluetoothQr() {
        presenter.startMode(context, ConnectActivity.BT_JOIN);
        String btQr = QrUtil.btPayload("Pixel-Host", "uuid-123");

        presenter.onQrScanned(context, btQr);

        verify(interactor).joinBluetooth(eq(context), eq("Pixel-Host"), eq("uuid-123"), any(), any(), any());
    }

    @Test
    public void onQrScanned_invalidJsonShowsToastAndFinishes() {
        presenter.startMode(context, ConnectActivity.HOTSPOT_JOIN);

        presenter.onQrScanned(context, "not-json-at-all");

        verify(view).showToast("Not a valid QR");
        verify(view).finishScreen();
    }

    @Test
    public void onQrScanned_nullContentsFinishesWithoutToast() {
        presenter.onQrScanned(context, null);

        verify(view).finishScreen();
        verify(view, never()).showToast(any());
        verifyNoInteractions(interactor);
    }
}
