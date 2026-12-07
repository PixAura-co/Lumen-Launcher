package com.lumen.launcher;

import android.content.Context;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

/**
 * Android 4.4 (API 19) ships TLS 1.1/1.2 but leaves them off for client sockets, and its trust store
 * predates Let's Encrypt's ISRG roots (so f-droid.org fails with a handshake error even with TLS 1.2).
 * This factory enables TLSv1.2 on every socket and adds the bundled ISRG Root X1/X2 as extra trust
 * anchors next to the system store. It never replaces system trust, it only extends it.
 */
final class Tls12SocketFactory extends SSLSocketFactory {
    private static final String[] PREFERRED = {"TLSv1.2", "TLSv1.1", "TLSv1"};
    private static volatile SSLSocketFactory shared;

    private final SSLSocketFactory delegate;

    private Tls12SocketFactory(SSLSocketFactory delegate) {
        this.delegate = delegate;
    }

    /** Shared, lazily built factory for HttpsURLConnection.setSSLSocketFactory(). */
    static SSLSocketFactory get(Context c) throws Exception {
        SSLSocketFactory f = shared;
        if (f == null) {
            synchronized (Tls12SocketFactory.class) {
                f = shared;
                if (f == null) {
                    f = new Tls12SocketFactory(buildContext(c).getSocketFactory());
                    shared = f;
                }
            }
        }
        return f;
    }

    private static SSLContext buildContext(Context c) throws Exception {
        TrustManagerFactory sysTmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        sysTmf.init((KeyStore) null);
        final X509TrustManager sys = firstX509(sysTmf.getTrustManagers());

        KeyStore extra = KeyStore.getInstance(KeyStore.getDefaultType());
        extra.load(null, null);
        CertificateFactory cf = CertificateFactory.getInstance("X.509");
        int[] raws = {R.raw.isrg_root_x1, R.raw.isrg_root_x2};
        for (int i = 0; i < raws.length; i++) {
            InputStream in = c.getResources().openRawResource(raws[i]);
            try {
                Certificate cert = cf.generateCertificate(in);
                extra.setCertificateEntry("isrg" + i, cert);
            } finally {
                try {
                    in.close();
                } catch (IOException ignored) {
                    // nothing to do
                }
            }
        }
        TrustManagerFactory extraTmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        extraTmf.init(extra);
        final X509TrustManager ext = firstX509(extraTmf.getTrustManagers());

        X509TrustManager combined = new X509TrustManager() {
            @Override
            public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
                sys.checkClientTrusted(chain, authType);
            }

            @Override
            public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
                try {
                    sys.checkServerTrusted(chain, authType);
                } catch (CertificateException first) {
                    try {
                        ext.checkServerTrusted(chain, authType);
                    } catch (CertificateException second) {
                        throw first;
                    }
                }
            }

            @Override
            public X509Certificate[] getAcceptedIssuers() {
                X509Certificate[] a = sys.getAcceptedIssuers();
                X509Certificate[] b = ext.getAcceptedIssuers();
                X509Certificate[] all = Arrays.copyOf(a, a.length + b.length);
                System.arraycopy(b, 0, all, a.length, b.length);
                return all;
            }
        };

        SSLContext ctx;
        try {
            ctx = SSLContext.getInstance("TLSv1.2");
        } catch (Exception e) {
            ctx = SSLContext.getInstance("TLS");
        }
        ctx.init(null, new TrustManager[]{combined}, null);
        return ctx;
    }

    private static X509TrustManager firstX509(TrustManager[] tms) throws Exception {
        for (TrustManager tm : tms) {
            if (tm instanceof X509TrustManager) {
                return (X509TrustManager) tm;
            }
        }
        throw new IllegalStateException("No X509TrustManager available");
    }

    private Socket patch(Socket s) {
        if (s instanceof SSLSocket) {
            SSLSocket ss = (SSLSocket) s;
            try {
                List<String> supported = Arrays.asList(ss.getSupportedProtocols());
                List<String> enable = new ArrayList<String>();
                for (String p : PREFERRED) {
                    if (supported.contains(p)) {
                        enable.add(p);
                    }
                }
                if (!enable.isEmpty()) {
                    ss.setEnabledProtocols(enable.toArray(new String[0]));
                }
            } catch (Exception ignored) {
                // keep the platform defaults
            }
        }
        return s;
    }

    @Override public String[] getDefaultCipherSuites() {
        return delegate.getDefaultCipherSuites();
    }

    @Override public String[] getSupportedCipherSuites() {
        return delegate.getSupportedCipherSuites();
    }

    @Override public Socket createSocket(Socket s, String host, int port, boolean autoClose) throws IOException {
        return patch(delegate.createSocket(s, host, port, autoClose));
    }

    @Override public Socket createSocket(String host, int port) throws IOException {
        return patch(delegate.createSocket(host, port));
    }

    @Override public Socket createSocket(String host, int port, InetAddress localHost, int localPort) throws IOException {
        return patch(delegate.createSocket(host, port, localHost, localPort));
    }

    @Override public Socket createSocket(InetAddress host, int port) throws IOException {
        return patch(delegate.createSocket(host, port));
    }

    @Override public Socket createSocket(InetAddress address, int port, InetAddress localAddress, int localPort) throws IOException {
        return patch(delegate.createSocket(address, port, localAddress, localPort));
    }

    @Override public Socket createSocket() throws IOException {
        return patch(delegate.createSocket());
    }
}
