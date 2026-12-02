package platform.qa.utils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.AssertionsForClassTypes.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.when;

import io.fabric8.kubernetes.api.model.ObjectMeta;
import io.fabric8.kubernetes.api.model.Pod;
import io.fabric8.kubernetes.api.model.PodList;
import java.lang.reflect.Constructor;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import platform.qa.entities.Redis;
import platform.qa.entities.Service;
import platform.qa.entities.ServiceConfiguration;
import platform.qa.entities.User;
import platform.qa.extension.SocketAnalyzer;
import platform.qa.oc.OkdClient;

class OrchestratorServiceProviderTest {

  private OkdClient ocClient;
  private ServiceConfiguration config;
  private String someString = "pass";

  @BeforeEach
  void setup() {
    ocClient = mock(OkdClient.class);
    config = mock(ServiceConfiguration.class);
  }

  @Test
  void shouldThrowWhenConstructorInvoked() throws Exception {
    Constructor<OrchestratorServiceProvider> constructor =
        OrchestratorServiceProvider.class.getDeclaredConstructor();
    constructor.setAccessible(true);

    assertThatThrownBy(constructor::newInstance)
        .hasCauseInstanceOf(IllegalStateException.class)
        .hasRootCauseMessage("Utility class");
  }

  @Test
  void shouldReturnFirstSortedMatchingPod() {
    when(config.getPodLabel()).thenReturn("redis");

    Pod pod1 = new Pod();
    pod1.setMetadata(new ObjectMeta());
    pod1.getMetadata().setName("redis-2");

    Pod pod2 = new Pod();
    pod2.setMetadata(new ObjectMeta());
    pod2.getMetadata().setName("redis-1");

    PodList podList = new PodList();
    podList.setItems(List.of(pod1, pod2));

    String result = OrchestratorServiceProvider.getPodToForward(config, podList);

    assertThat(result).isEqualTo("redis-1");
  }

  @Test
  void shouldReturnNullWhenNoMatchingPods() {
    when(config.getPodLabel()).thenReturn("redis");

    Pod pod = new Pod();
    pod.setMetadata(new ObjectMeta());
    pod.getMetadata().setName("postgres");

    PodList podList = new PodList();
    podList.setItems(List.of(pod));

    assertThat(OrchestratorServiceProvider.getPodToForward(config, podList)).isNull();
  }

  @Test
  void shouldIgnorePodsWithoutMetadata() {
    when(config.getPodLabel()).thenReturn("redis");

    Pod pod = new Pod();

    PodList list = new PodList();
    list.setItems(List.of(pod));

    assertThat(OrchestratorServiceProvider.getPodToForward(config, list)).isNull();
  }

  @Test
  void shouldReturnNullWhenPortForwardingDisabled() {
    when(config.isPortForwarding()).thenReturn(false);
    when(config.getNamespace()).thenReturn("test");

    PodList podList = new PodList();
    podList.setItems(List.of());

    when(ocClient.getPodList("test")).thenReturn(podList);

    Redis redis = OrchestratorServiceProvider.getRedisService(ocClient, config, new User());

    assertThat(redis).isNull();
  }

  @Test
  void shouldThrowWhenNamespaceIsBlank() {
    when(ocClient.getNamespace()).thenReturn("");

    assertThatThrownBy(() -> OrchestratorServiceProvider.getDbPodService(ocClient, config))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Namespace must not be null or blank");
  }

  @Test
  void shouldReturnDecodedPassword() {
    Map<String, String> secrets =
        Map.of(
            "password",
            Base64.getEncoder().encodeToString("secret".getBytes(StandardCharsets.UTF_8)));

    when(ocClient.getSecretsByName("secret")).thenReturn(secrets);

    String result =
        OrchestratorServiceProvider.getPasswordFromSecretByKey(ocClient, "secret", "password");

    assertThat(result).isEqualTo("secret");
  }

  @Test
  void shouldReturnUserFromSecret() {
    Map<String, String> secrets = new HashMap<>();
    secrets.put(
        "dbName", Base64.getEncoder().encodeToString("admin".getBytes(StandardCharsets.UTF_8)));
    secrets.put(
        "dbPass", Base64.getEncoder().encodeToString("pwd".getBytes(StandardCharsets.UTF_8)));

    when(ocClient.getSecretsByName("secret")).thenReturn(secrets);

    User user =
        OrchestratorServiceProvider.getUserSecretsBySecretNameAndKey(ocClient, "secret", "db");

    assertThat(user.getLogin()).isEqualTo("admin");
    assertThat(user.getPassword()).isEqualTo("pwd");
  }

  @Test
  void shouldReturnServiceUsingPortForwarding() {
    when(config.isPortForwarding()).thenReturn(true);
    when(config.getPodLabel()).thenReturn("pod");
    when(config.getRoute()).thenReturn("route");
    when(config.getDefaultPort()).thenReturn(8080);

    when(ocClient.performPortForwarding("pod", "route", 8080)).thenReturn(9090);

    var service = OrchestratorServiceProvider.getService(ocClient, config);

    assertThat(service.getUrl()).isEqualTo("http://localhost:9090/");
  }

  @Test
  void shouldReturnServiceWithUserUsingPortForwarding() {
    User user = new User("login", "password");

    when(config.isPortForwarding()).thenReturn(true);
    when(config.getPodLabel()).thenReturn("pod");
    when(config.getRoute()).thenReturn("route");
    when(config.getDefaultPort()).thenReturn(8080);

    when(ocClient.performPortForwarding("pod", "route", 8080)).thenReturn(9090);

    var service = OrchestratorServiceProvider.getService(ocClient, config, user);

    assertThat(service.getUrl()).isEqualTo("http://localhost:9090/");
    assertThat(service.getUser()).isEqualTo(user);
  }

  @Test
  void shouldReturnExistingRoute() {
    when(config.isPortForwarding()).thenReturn(false);
    when(config.getRoute()).thenReturn("registry");

    HashMap<String, String> routes = new HashMap<>();
    routes.put("registry", "https://registry");

    when(ocClient.getRoutes()).thenReturn(routes);

    var service = OrchestratorServiceProvider.getService(ocClient, config);

    assertThat(service.getUrl()).isEqualTo("https://registry");
  }

  @Test
  void shouldCreateDbService() {
    when(config.isPortForwarding()).thenReturn(true);
    when(config.getPodLabel()).thenReturn("pod");
    when(config.getRoute()).thenReturn("route");
    when(config.getDefaultPort()).thenReturn(5432);
    when(config.getSecret()).thenReturn("secret");

    when(ocClient.getNamespace()).thenReturn("ns");

    Pod pod = new Pod();
    pod.setMetadata(new ObjectMeta());
    pod.getMetadata().setName("route-0");

    PodList list = new PodList();
    list.setItems(List.of(pod));

    when(ocClient.getPodList("ns")).thenReturn(list);
    when(ocClient.performPortForwarding("pod", "route", 5432)).thenReturn(15432);

    User credentials = new User();
    credentials.setLogin("postgres");
    credentials.setPassword(someString);

    when(ocClient.getCredentials("secret")).thenReturn(credentials);

    var db = OrchestratorServiceProvider.getDbService(ocClient, config);

    assertThat(db.getUser()).isEqualTo("postgres");
    assertThat(db.getPassword()).isEqualTo(someString);
    assertThat(db.getUrl()).startsWith("jdbc:postgresql://localhost:");
  }

  @Test
  void shouldWrapExceptionWhenPortForwardingFails() {
    when(ocClient.getNamespace()).thenReturn("ns");
    when(config.getRoute()).thenReturn("route");
    when(config.getPodLabel()).thenReturn("pod");
    when(config.getDefaultPort()).thenReturn(5432);

    Pod pod = new Pod();
    pod.setMetadata(new ObjectMeta());
    pod.getMetadata().setName("route-0");

    PodList list = new PodList();
    list.setItems(List.of(pod));

    when(ocClient.getPodList("ns")).thenReturn(list);

    when(ocClient.performPortForwarding("pod", "route", 5432))
        .thenThrow(new RuntimeException("boom"));

    assertThatThrownBy(() -> OrchestratorServiceProvider.getDbPodService(ocClient, config))
        .isInstanceOf(RuntimeException.class)
        .hasMessageContaining("Could not retrieve DB pod service");
  }

  @Test
  void shouldReturnRedisService() {
    try (MockedConstruction<SocketAnalyzer> socket = mockConstruction(SocketAnalyzer.class,
        (mock, context) -> when(mock.getAvailablePort()).thenReturn(7777))) {

      when(config.isPortForwarding()).thenReturn(true);
      when(config.getNamespace()).thenReturn("ns");
      when(config.getPodLabel()).thenReturn("redis");
      when(config.getDefaultPort()).thenReturn(6379);

      Pod pod = new Pod();
      pod.setMetadata(new ObjectMeta());
      pod.getMetadata().setName("redis-0");

      PodList list = new PodList();
      list.setItems(List.of(pod));

      when(ocClient.getPodList("ns")).thenReturn(list);

      User user = new User();
      user.setPassword(someString);

      when(ocClient.performPortForwarding("redis", "redis-0", 6379)).thenReturn(6379);

      Redis redis = OrchestratorServiceProvider.getRedisService(ocClient, config, user);

      assertThat(redis.getUrl()).isEqualTo("http://localhost:7777/");
    }
  }

  @Test
  void shouldReturnEmptyRedisServicesWhenNoMatchingPods() {
    when(ocClient.getNamespace()).thenReturn("ns");
    when(config.getPodLabel()).thenReturn("redis");

    PodList list = new PodList();
    list.setItems(List.of());

    when(ocClient.getPodList("ns")).thenReturn(list);

    List<Redis> result = OrchestratorServiceProvider.getRedisServices(ocClient, config, new User());

    assertThat(result).isEmpty();
  }

  @Test
  void shouldReturnRedisServices() {
    when(ocClient.getNamespace()).thenReturn("ns");

    when(config.getPodLabel()).thenReturn("redis");
    when(config.isPortForwarding()).thenReturn(true);
    when(config.getDefaultPort()).thenReturn(6379);

    User user = new User();
    user.setPassword(someString);

    Pod pod = new Pod();
    pod.setMetadata(new ObjectMeta());
    pod.getMetadata().setName("redis-0");

    PodList list = new PodList();
    list.setItems(List.of(pod));

    when(ocClient.getPodList("ns")).thenReturn(list);

    when(ocClient.performPortForwarding("app.kubernetes.io/name=redis-sentinel", "redis-0", 6379))
        .thenReturn(16379);

    List<Redis> result = OrchestratorServiceProvider.getRedisServices(ocClient, config, user);

    assertThat(result).hasSize(1);
    assertThat(result.get(0).getUrl()).isEqualTo("http://localhost:16379/");
  }

  @Test
  void shouldThrowWhenRedisPortForwardFails() {
    when(ocClient.getNamespace()).thenReturn("ns");

    when(config.getPodLabel()).thenReturn("redis");
    when(config.isPortForwarding()).thenReturn(true);
    when(config.getDefaultPort()).thenReturn(6379);

    Pod pod = new Pod();
    pod.setMetadata(new ObjectMeta());
    pod.getMetadata().setName("redis-0");

    PodList list = new PodList();
    list.setItems(List.of(pod));

    when(ocClient.getPodList("ns")).thenReturn(list);

    when(ocClient.performPortForwarding(any(), any(), anyInt()))
        .thenThrow(new RuntimeException("boom"));

    assertThatThrownBy(
            () -> OrchestratorServiceProvider.getRedisServices(ocClient, config, new User()))
        .isInstanceOf(RuntimeException.class);
  }

  @Test
  void shouldReturnExistingRouteWithUser() {
    User user = new User();

    when(config.isPortForwarding()).thenReturn(false);
    when(config.getRoute()).thenReturn("route");

    HashMap<String, String> routes = new HashMap<>();
    routes.put("route", "https://host");

    when(ocClient.getRoutes()).thenReturn(routes);

    Service service = OrchestratorServiceProvider.getService(ocClient, config, user);

    assertThat(service.getUrl()).isEqualTo("https://host");
    assertThat(service.getUser()).isEqualTo(user);
  }
}
