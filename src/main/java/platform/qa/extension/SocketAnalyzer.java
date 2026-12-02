package platform.qa.extension;

import java.io.IOException;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLServerSocketFactory;

/** Provides an available TCP port. */
public final class SocketAnalyzer {

  public int getAvailablePort() throws IOException {
    try (SSLServerSocket serverSocket =
        (SSLServerSocket) SSLServerSocketFactory.getDefault().createServerSocket(0)) {
      return serverSocket.getLocalPort();
    }
  }
}
