package com.example.webrtc01.webrtc;

import android.content.Context;
import android.util.Log;

import com.example.webrtc01.utils.DataModel;
import com.example.webrtc01.utils.DataModelType;
import com.google.gson.Gson;

import org.webrtc.AudioSource;
import org.webrtc.AudioTrack;
import org.webrtc.Camera2Enumerator;
import org.webrtc.CameraVideoCapturer;
import org.webrtc.DefaultVideoDecoderFactory;
import org.webrtc.DefaultVideoEncoderFactory;
import org.webrtc.EglBase;
import org.webrtc.IceCandidate;
import org.webrtc.MediaConstraints;
import org.webrtc.MediaStream;
import org.webrtc.PeerConnection;
import org.webrtc.PeerConnectionFactory;
import org.webrtc.SessionDescription;
import org.webrtc.SurfaceTextureHelper;
import org.webrtc.SurfaceViewRenderer;
import org.webrtc.VideoSource;
import org.webrtc.VideoTrack;

import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

public class WebRTCClient {

    private final Gson gson = new Gson();
    private final Context context;
    private final String username;
    private final EglBase.Context eglBaseContext = EglBase.create().getEglBaseContext();
    private PeerConnectionFactory peerConnectionFactory;
    private PeerConnection peerConnection;
    private final List<PeerConnection.IceServer> iceServer = new ArrayList<>();
    private CameraVideoCapturer videoCapturer;
    private VideoSource localVideoSource;
    private AudioSource localAudioSource;
    private final String localTrackId = "local_track";
    private final String localStreamId = "local_stream";
    private VideoTrack localVideoTrack;
    private AudioTrack localAudioTrack;
    private MediaStream localStream;
    private final MediaConstraints mediaConstraints = new MediaConstraints();

    // 🔑 NEW: shared passphrase derived key
    private static byte[] sharedKey = null; // static so both repos/clients access same
    private static String sharedKeyOwner = null;

    public Listener listener;

    public WebRTCClient(Context context, PeerConnection.Observer observer, String username) {
        this.context = context;
        this.username = username;
        initPeerConnectionFactory();
        peerConnectionFactory = createPeerConnectionFactory();

        // default STUN/TURN
        iceServer.add(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer());
        iceServer.add(PeerConnection.IceServer.builder("turn:a.relay.metered.ca:443?transport=tcp")
                .setUsername("83eebabf8b4cce9d5dbcb649")
                .setPassword("2D7JvfkOQtBdYW3R").createIceServer());

        peerConnection = createPeerConnection(observer);

        localVideoSource = peerConnectionFactory.createVideoSource(false);
        localAudioSource = peerConnectionFactory.createAudioSource(new MediaConstraints());
        mediaConstraints.mandatory.add(new MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"));
        mediaConstraints.mandatory.add(new MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"));

        // 🔑 Try to register encryption if we already have a key
        if (sharedKey != null) {
            Log.d("SecureWebRTC", "Using sharedKey (length=" + sharedKey.length + ") for " + username);
        } else {
            Log.w("SecureWebRTC", "No sharedKey yet for " + username);
        }
    }

    // 🔑 helper to set the passphrase -> key
    public static void setSharedPassphrase(String owner, char[] passphrase) {
        try {
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            byte[] key = sha256.digest(new String(passphrase).getBytes());
            sharedKey = key;
            sharedKeyOwner = owner;
            Log.d("SecureWebRTC", "Shared passphrase set by " + owner + ", derivedKey=" + bytesToHex(key));
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static String bytesToHex(byte[] data) {
        StringBuilder sb = new StringBuilder();
        for (byte b : data) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    // -------- initialization --------

    private void initPeerConnectionFactory() {
        PeerConnectionFactory.InitializationOptions options =
                PeerConnectionFactory.InitializationOptions.builder(context)
                        .setFieldTrials("WebRTC-H264HighProfile/Enabled/")
                        .setEnableInternalTracer(true)
                        .createInitializationOptions();
        PeerConnectionFactory.initialize(options);
    }

    private PeerConnectionFactory createPeerConnectionFactory() {
        PeerConnectionFactory.Options options = new PeerConnectionFactory.Options();
        options.disableEncryption = false;
        options.disableNetworkMonitor = false;
        return PeerConnectionFactory.builder()
                .setVideoEncoderFactory(new DefaultVideoEncoderFactory(eglBaseContext, true, true))
                .setVideoDecoderFactory(new DefaultVideoDecoderFactory(eglBaseContext))
                .setOptions(options).createPeerConnectionFactory();
    }

    private PeerConnection createPeerConnection(PeerConnection.Observer observer) {
        return peerConnectionFactory.createPeerConnection(iceServer, observer);
    }

    public void initSurfaceViewRendere(SurfaceViewRenderer viewRenderer) {
        viewRenderer.setEnableHardwareScaler(true);
        viewRenderer.setMirror(true);
        viewRenderer.init(eglBaseContext, null);
    }

    public void initLocalSurfaceView(SurfaceViewRenderer view) {
        initSurfaceViewRendere(view);
        startLocalVideoStreaming(view);
    }

    private void startLocalVideoStreaming(SurfaceViewRenderer view) {
        SurfaceTextureHelper helper = SurfaceTextureHelper.create(
                Thread.currentThread().getName(), eglBaseContext
        );

        videoCapturer = getVideoCapturer();
        videoCapturer.initialize(helper, context, localVideoSource.getCapturerObserver());
        videoCapturer.startCapture(480, 360, 15);

        localVideoTrack = peerConnectionFactory.createVideoTrack(localTrackId + "_video", localVideoSource);
        localVideoTrack.addSink(view);

        localAudioTrack = peerConnectionFactory.createAudioTrack(localTrackId + "_audio", localAudioSource);
        localStream = peerConnectionFactory.createLocalMediaStream(localStreamId);
        localStream.addTrack(localVideoTrack);
        localStream.addTrack(localAudioTrack);
        peerConnection.addStream(localStream);
    }

    private CameraVideoCapturer getVideoCapturer() {
        Camera2Enumerator enumerator = new Camera2Enumerator(context);
        String[] deviceNames = enumerator.getDeviceNames();
        for (String device : deviceNames) {
            if (enumerator.isFrontFacing(device)) {
                return enumerator.createCapturer(device, null);
            }
        }
        throw new IllegalStateException("Front facing camera not found");
    }

    public void initRemoteSurfaceView(SurfaceViewRenderer view) {
        initSurfaceViewRendere(view);
    }

    // -------- call negotiation --------

    public void call(String target) {
        try {
            peerConnection.createOffer(new MySdpObserver() {
                @Override
                public void onCreateSuccess(SessionDescription sessionDescription) {
                    super.onCreateSuccess(sessionDescription);
                    Log.d("WebRTCClient", "📤 Created OFFER SDP:\n" + sessionDescription.description);

                    peerConnection.setLocalDescription(new MySdpObserver() {
                        @Override
                        public void onSetSuccess() {
                            super.onSetSuccess();
                            Log.d("WebRTCClient", "✅ Local OFFER set successfully");
                            if (listener != null) {
                                listener.onTransferDataToOtherPeer(new DataModel(
                                        target, username, sessionDescription.description, DataModelType.Offer
                                ));
                            }
                        }
                    }, sessionDescription);
                }

                @Override
                public void onCreateFailure(String s) {
                    Log.e("WebRTCClient", "❌ Failed to create OFFER: " + s);
                }
            }, mediaConstraints);
        } catch (Exception e) {
            Log.e("WebRTCClient", "❌ Exception in call()", e);
        }
    }

    public void answer(String target) {
        try {
            peerConnection.createAnswer(new MySdpObserver() {
                @Override
                public void onCreateSuccess(SessionDescription sessionDescription) {
                    super.onCreateSuccess(sessionDescription);
                    Log.d("WebRTCClient", "📤 Created ANSWER SDP:\n" + sessionDescription.description);

                    peerConnection.setLocalDescription(new MySdpObserver() {
                        @Override
                        public void onSetSuccess() {
                            super.onSetSuccess();
                            Log.d("WebRTCClient", "✅ Local ANSWER set successfully");
                            if (listener != null) {
                                listener.onTransferDataToOtherPeer(new DataModel(
                                        target, username, sessionDescription.description, DataModelType.Answer
                                ));
                            }
                        }
                    }, sessionDescription);
                }

                @Override
                public void onCreateFailure(String s) {
                    Log.e("WebRTCClient", "❌ Failed to create ANSWER: " + s);
                }
            }, mediaConstraints);
        } catch (Exception e) {
            Log.e("WebRTCClient", "❌ Exception in answer()", e);
        }
    }

    public void onRemoteSessionReceived(SessionDescription sessionDescription) {
        Log.d("WebRTCClient", "📥 Received remote SDP (" + sessionDescription.type + "):\n"
                + sessionDescription.description);
        peerConnection.setRemoteDescription(new MySdpObserver(), sessionDescription);
    }

    public void addIceCandidate(IceCandidate iceCandidate) {
        if (peerConnection != null) {
            Log.d("WebRTCClient", "📥 Adding ICE candidate: " + iceCandidate.sdp);
            peerConnection.addIceCandidate(iceCandidate);
        }
    }

    public void sendIceCandidate(IceCandidate iceCandidate, String target) {
        Log.d("WebRTCClient", "📤 Sending ICE candidate: " + iceCandidate.sdp);
        addIceCandidate(iceCandidate);
        if (listener != null) {
            listener.onTransferDataToOtherPeer(new DataModel(
                    target, username, gson.toJson(iceCandidate), DataModelType.IceCandidate
            ));
        }
    }

    // -------- controls --------

    public void switchCamera() {
        if (videoCapturer != null) {
            videoCapturer.switchCamera(null);
        }
    }

    public void toggleVideo(Boolean shouldBeMuted) {
        if (localVideoTrack != null) {
            localVideoTrack.setEnabled(!shouldBeMuted);
        }
    }

    public void toggleAudio(Boolean shouldBeMuted) {
        if (localAudioTrack != null) {
            localAudioTrack.setEnabled(!shouldBeMuted);
        }
    }

    public void closeConnection() {
        try {
            if (localVideoTrack != null) localVideoTrack.dispose();
            if (videoCapturer != null) {
                videoCapturer.stopCapture();
                videoCapturer.dispose();
            }
            if (peerConnection != null) peerConnection.close();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    // -------- listener --------

    public interface Listener {
        void onTransferDataToOtherPeer(DataModel model);
    }
}
