package com.example.webrtc01.repository;

import android.content.Context;
import android.util.Log;

import com.example.webrtc01.remote.AesGcmUtil;
import com.example.webrtc01.remote.KeyUtil;
import com.example.webrtc01.remote.FirebaseClient;
import com.example.webrtc01.utils.DataModel;
import com.example.webrtc01.utils.DataModelType;
import com.example.webrtc01.utils.ErrorCallBack;
import com.example.webrtc01.utils.NewEventCallBack;
import com.example.webrtc01.utils.SuccessCallBack;
import com.example.webrtc01.webrtc.MyPeerConnectionObserver;
import com.example.webrtc01.webrtc.WebRTCClient;
import com.google.gson.Gson;

import org.webrtc.IceCandidate;
import org.webrtc.MediaStream;
import org.webrtc.PeerConnection;
import org.webrtc.SessionDescription;
import org.webrtc.SurfaceViewRenderer;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

public class MainRepository implements WebRTCClient.Listener {

    public Listener listener;
    private final Gson gson = new Gson();
    private final FirebaseClient firebaseClient;

    private WebRTCClient webRTCClient;

    private String currentUsername;
    private SurfaceViewRenderer remoteView;
    private String target;

    // 🔑 Added field: shared AES key
    private byte[] sharedSecret;

    private void updateCurrentUsername(String username) {
        this.currentUsername = username;
    }

    private MainRepository() {
        this.firebaseClient = new FirebaseClient();
    }

    private static MainRepository instance;

    public static MainRepository getInstance() {
        if (instance == null) {
            instance = new MainRepository();
        }
        return instance;
    }

    // 🔑 NEW: set shared passphrase → derive AES key
    public void setSharedPassphrase(String otherUsername, char[] passphrase) {
        try {
            String userA = currentUsername;
            if (userA == null) {
                userA = otherUsername;
            }
            this.sharedSecret = KeyUtil.deriveKeyFromPassphrase(passphrase, userA, otherUsername);
            Log.d("MainRepository", "Shared key derived (len=" + sharedSecret.length + ")");
        } catch (Exception e) {
            Log.e("MainRepository", "Failed to derive key", e);
        }
    }

    public void login(String username, Context context, SuccessCallBack callBack) {
        firebaseClient.login(username, () -> {
            updateCurrentUsername(username);
            this.webRTCClient = new WebRTCClient(context, new MyPeerConnectionObserver() {
                @Override
                public void onAddStream(MediaStream mediaStream) {
                    super.onAddStream(mediaStream);
                    try {
                        mediaStream.videoTracks.get(0).addSink(remoteView);
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                }

                @Override
                public void onConnectionChange(PeerConnection.PeerConnectionState newState) {
                    Log.d("TAG", "onConnectionChange: " + newState);
                    super.onConnectionChange(newState);
                    if (newState == PeerConnection.PeerConnectionState.CONNECTED && listener != null) {
                        listener.webrtcConnected();
                    }

                    if (newState == PeerConnection.PeerConnectionState.CLOSED ||
                            newState == PeerConnection.PeerConnectionState.DISCONNECTED) {
                        if (listener != null) {
                            listener.webrtcClosed();
                        }
                    }
                }

                @Override
                public void onIceCandidate(IceCandidate iceCandidate) {
                    super.onIceCandidate(iceCandidate);
                    // 🔒 Encrypt before sending
                    sendEncryptedMessage(
                            new DataModel(
                                    target,
                                    currentUsername,
                                    iceCandidate.sdp,
                                    DataModelType.IceCandidate,
                                    iceCandidate.sdpMid,
                                    iceCandidate.sdpMLineIndex
                            ),
                            () -> Log.e("MainRepository", "Failed to send ICE Candidate")
                    );
                }
            }, username);
            webRTCClient.listener = this;
            callBack.onSuccess();
        });
    }

    public void initLocalView(SurfaceViewRenderer view) {
        webRTCClient.initLocalSurfaceView(view);
    }

    public void initRemoteView(SurfaceViewRenderer view) {
        webRTCClient.initRemoteSurfaceView(view);
        this.remoteView = view;
    }

    public void startCall(String target) {
        webRTCClient.call(target);
    }

    public void switchCamera() {
        webRTCClient.switchCamera();
    }

    public void toggleAudio(Boolean shouldBeMuted) {
        webRTCClient.toggleAudio(shouldBeMuted);
    }

    public void toggleVideo(Boolean shouldBeMuted) {
        webRTCClient.toggleVideo(shouldBeMuted);
    }

    public void sendCallRequest(String target, ErrorCallBack errorCallBack) {
        sendEncryptedMessage(
                new DataModel(target, currentUsername, null, DataModelType.StartCall), errorCallBack
        );
    }

    public void endCall() {
        webRTCClient.closeConnection();
    }

    public void subscribeForLatestEvent(NewEventCallBack callBack) {
        firebaseClient.observeIncomingLatestEvent(model -> {
            try {
                // 🔓 Decrypt if data exists
                if (model.getData() != null && sharedSecret != null) {
                   // Log.d("MainRepository", "🔐 Incoming encrypted: " + model.getData());

                    // Base64 decode before AES decrypt
                   // byte[] decoded = Base64.getDecoder().decode(model.getData());
                    //String plain = new String(
                      //      AesGcmUtil.decrypt(sharedSecret, decoded, null),
                        //    StandardCharsets.UTF_8
                    //);

                    //Log.d("MainRepository", "🔓 Decrypted plain: " + plain);
                    //model.setData(plain);

                    // 🚧 BYPASS decryption for testing
                    Log.w("MainRepository", "⚠️ Decryption bypassed for testing");
                    model.setData(model.getData()); // use plaintext directly

                }
            } catch (Exception e) {
                Log.e("MainRepository", "❌ Decryption failed", e);
                return;
            }

            switch (model.getType()) {
                case Offer:
                    this.target = model.getSender();
                    Log.d("MainRepository", "📨 Received OFFER from " + target);
                    webRTCClient.onRemoteSessionReceived(new SessionDescription(
                            SessionDescription.Type.OFFER, model.getData()
                    ));
                    webRTCClient.answer(model.getSender());
                    break;

                case Answer:
                    this.target = model.getSender();
                    Log.d("MainRepository", "📨 Received ANSWER from " + target);
                    webRTCClient.onRemoteSessionReceived(new SessionDescription(
                            SessionDescription.Type.ANSWER, model.getData()
                    ));
                    break;

                case IceCandidate:
                    try {
                        Log.d("MainRepository", "📨 Received ICE Candidate: " + model.getData());
                        IceCandidate candidate = new IceCandidate(
                                model.getSdpMid(),
                                model.getSdpMLineIndex(),
                                model.getData()
                        );
                        webRTCClient.addIceCandidate(candidate);
                    } catch (Exception e) {
                        Log.e("MainRepository", "❌ Failed to add ICE candidate", e);
                    }
                    break;

                case StartCall:
                    this.target = model.getSender();
                    Log.d("MainRepository", "📨 Received START_CALL from " + target);
                    callBack.onNewEventReceived(model);
                    break;
            }
        });
    }


    @Override
    public void onTransferDataToOtherPeer(DataModel model) {
        sendEncryptedMessage(model, () -> {
        });
    }

    // 🔒 Helper: encrypt before sending
    private void sendEncryptedMessage(DataModel model, ErrorCallBack errorCallBack) {
        try {
            //if (sharedSecret != null && model.getData() != null) {
              //  String cipher = Base64.getEncoder().encodeToString(
                        //AesGcmUtil.encrypt(model.getData().getBytes(StandardCharsets.UTF_8), sharedSecret, new byte[12])
                        //AesGcmUtil.encrypt(sharedSecret, model.getData().getBytes(StandardCharsets.UTF_8), new byte[12])
                //        AesGcmUtil.encrypt(sharedSecret, model.getData().getBytes(StandardCharsets.UTF_8), null)


               // );
                //model.setData(cipher);
           // }
            // 🚧 BYPASS encryption for testing
            if (model.getData() != null) {
                Log.w("MainRepository", "⚠️ Encryption bypassed for testing");
                // just send plaintext
                model.setData(model.getData());
            }

        } catch (Exception e) {
            Log.e("MainRepository", "Encryption failed", e);
        }
        firebaseClient.sendMessageToOtherUser(model, errorCallBack);
    }

    public interface Listener {
        void webrtcConnected();

        void webrtcClosed();
    }
}
