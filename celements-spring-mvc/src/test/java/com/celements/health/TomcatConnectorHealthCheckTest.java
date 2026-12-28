package com.celements.health;

import static org.junit.Assert.*;

import java.util.concurrent.TimeUnit;

import javax.management.MBeanServer;
import javax.management.MBeanServerFactory;
import javax.management.ObjectName;

import org.junit.Before;
import org.junit.Test;

import com.celements.health.HealthCheck.Scope;
import com.celements.health.HealthCheck.Status;

public class TomcatConnectorHealthCheckTest {

  private final MBeanServer server = MBeanServerFactory.newMBeanServer();
  private final Connector app = new Connector();
  private final Connector management = new Connector();
  private TomcatConnectorHealthCheck check;
  private long seconds;

  @Before
  public void setUp() throws Exception {
    register(app, 18080);
    register(management, 19090);
    check = new TomcatConnectorHealthCheck(server, 18080, 30,
        () -> TimeUnit.SECONDS.toNanos(seconds));
  }

  private void register(Connector connector, int port) throws Exception {
    server.registerMBean(connector, new ObjectName("Catalina:type=Connector,port=" + port));
    for (String type : new String[] { "ThreadPool", "GlobalRequestProcessor" }) {
      server.registerMBean(connector, new ObjectName(
          "Catalina:type=" + type + ",name=\"http-nio-" + port + "\""));
    }
  }

  @Test
  public void test_check_lifecycleOverridesIdleWorkers() {
    app.busy = 0;
    management.state = "FAILED";
    assertStatus(0, Status.UP);
    for (String state : new String[] { "STARTING", "STOPPED", "FAILED" }) {
      app.state = state;
      assertStatus(1, Status.DOWN);
    }
    app.state = "STARTED";
    assertStatus(2, Status.UP);
  }

  @Test
  public void test_check_pauseAndResumeResetStallTimer() {
    assertStatus(0, Status.UP);
    app.paused = true;
    assertStatus(1, Status.DOWN);
    app.paused = false;
    assertStatus(31, Status.UP);
  }

  @Test
  public void test_check_stalledApplicationDespiteManagementProgress() {
    assertEquals(Scope.READINESS, check.scope());
    assertStatus(0, Status.UP);
    assertStatus(29, Status.UP);
    management.count++;
    assertStatus(30, Status.DOWN);
    app.count++;
    assertStatus(31, Status.UP);
    assertStatus(61, Status.DOWN);
    app.busy--;
    assertStatus(62, Status.UP);
    app.busy++;
    assertStatus(63, Status.UP);
  }

  @Test
  public void test_check_busyWithProgress() {
    for (int i = 0; i < 100; i += 5) {
      app.count++;
      assertStatus(i, Status.UP);
    }
  }

  @Test
  public void test_check_unavailableMetricsResetObservation() throws Exception {
    assertStatus(0, Status.UP);
    var pool = new ObjectName("Catalina:type=ThreadPool,name=\"http-nio-18080\"");
    server.unregisterMBean(pool);
    assertStatus(30, Status.DISABLED);
    server.registerMBean(app, pool);
    assertStatus(31, Status.UP);
  }

  private void assertStatus(long time, Status expected) {
    seconds = time;
    assertEquals(expected, check.check().toCompletableFuture().join().status());
  }

  public interface ConnectorMBean {

    String getstateName();

    boolean ispaused();

    int getcurrentThreadsBusy();

    int getmaxThreads();

    int getrequestCount();
  }

  public static class Connector implements ConnectorMBean {

    String state = "STARTED";
    boolean paused;
    int busy = 10;
    int count;

    @Override
    public String getstateName() {
      return state;
    }

    @Override
    public boolean ispaused() {
      return paused;
    }

    @Override
    public int getcurrentThreadsBusy() {
      return busy;
    }

    @Override
    public int getmaxThreads() {
      return 10;
    }

    @Override
    public int getrequestCount() {
      return count;
    }
  }
}
