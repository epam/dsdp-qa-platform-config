package platform.qa.extension;

import static org.assertj.core.api.Assertions.assertThat;

import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLServerSocketFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

@DisplayName("SocketAnalyzer Tests")
class SocketAnalyzerTest {

  @Nested
  @DisplayName("getAvailablePort()")
  class GetAvailablePortTests {

    @Test
    @DisplayName("Should return valid TCP port")
    void shouldReturnValidTcpPort() throws Exception {
      int port = new SocketAnalyzer().getAvailablePort();

      assertThat(port).isGreaterThan(0).isLessThanOrEqualTo(65535);
    }

    @Test
    @DisplayName("Should return reusable port")
    void shouldReturnReusablePort() throws Exception {
      int port = new SocketAnalyzer().getAvailablePort();

      try (SSLServerSocket socket =
          (SSLServerSocket) SSLServerSocketFactory.getDefault().createServerSocket(port)) {
        assertThat(socket.isBound()).isTrue();
        assertThat(socket.getLocalPort()).isEqualTo(port);
      }
    }

    @Test
    @DisplayName("Should return valid ports on multiple invocations")
    void shouldReturnValidPortsOnMultipleInvocations() throws Exception {
      int port1 = new SocketAnalyzer().getAvailablePort();
      int port2 = new SocketAnalyzer().getAvailablePort();
      int port3 = new SocketAnalyzer().getAvailablePort();

      assertThat(port1).isBetween(1, 65535);
      assertThat(port2).isBetween(1, 65535);
      assertThat(port3).isBetween(1, 65535);
    }
  }
}
