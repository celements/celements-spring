package com.celements.health;

import java.lang.management.ManagementFactory;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

import javax.inject.Inject;
import javax.management.JMException;
import javax.management.MBeanServer;
import javax.management.MalformedObjectNameException;
import javax.management.ObjectName;
import javax.validation.constraints.NotNull;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Sample the application connector on health requests, independently of the management pool. */
@Component
public class TomcatConnectorHealthCheck implements HealthCheck {

  private final MBeanServer server;
  private final ObjectName connector;
  private final ObjectName pool;
  private final ObjectName processor;
  private final long stallNanos;
  private final LongSupplier nanoTime;
  private long lastCount = -1;
  private long saturatedSince;

  @Inject
  public TomcatConnectorHealthCheck(@Value("${TOMCAT_PORT:8080}") int port,
      @Value("${TOMCAT_STALL_SECONDS:30}") int stallSeconds) throws MalformedObjectNameException {
    this(ManagementFactory.getPlatformMBeanServer(), port, stallSeconds, System::nanoTime);
  }

  TomcatConnectorHealthCheck(MBeanServer server, int port, int stallSeconds, LongSupplier nanoTime)
      throws MalformedObjectNameException {
    if (stallSeconds <= 0) {
      throw new IllegalArgumentException("TOMCAT_STALL_SECONDS must be positive");
    }
    this.server = server;
    connector = new ObjectName("Catalina:type=Connector,port=" + port);
    var name = ",name=" + ObjectName.quote("http-nio-" + port);
    pool = new ObjectName("Catalina:type=ThreadPool" + name);
    processor = new ObjectName("Catalina:type=GlobalRequestProcessor" + name);
    stallNanos = TimeUnit.SECONDS.toNanos(stallSeconds);
    this.nanoTime = nanoTime;
  }

  @Override
  @NotNull
  public String id() {
    return "tomcat.connector";
  }

  @Override
  @NotNull
  public Scope scope() {
    return Scope.READINESS;
  }

  @Override
  @NotNull
  public synchronized CompletionStage<@NotNull Result> check() {
    try {
      return CompletableFuture.completedFuture(sample());
    } catch (JMException | RuntimeException e) {
      lastCount = -1;
      return CompletableFuture.completedFuture(new Result(Status.DISABLED,
          "Application connector metrics unavailable: " + e.getMessage()));
    }
  }

  private Result sample() throws JMException {
    String state = (String) server.getAttribute(connector, "stateName");
    if (!"STARTED".equals(state)) {
      lastCount = -1;
      return new Result(Status.DOWN, "Application connector state: " + state);
    }
    // Pausing the endpoint leaves the connector lifecycle in STARTED.
    if ((boolean) server.getAttribute(pool, "paused")) {
      lastCount = -1;
      return new Result(Status.DOWN, "Application connector paused");
    }
    int busy = (int) server.getAttribute(pool, "currentThreadsBusy");
    int max = (int) server.getAttribute(pool, "maxThreads");
    if (busy < 0 || max <= 0) {
      lastCount = -1;
      return new Result(Status.DISABLED, "Application worker counts unavailable");
    }
    if (busy < max) {
      lastCount = -1;
      return new Result(Status.UP, "Application workers available");
    }
    long count = ((Number) server.getAttribute(processor, "requestCount")).longValue();
    long now = nanoTime.getAsLong();
    if (count != lastCount) {
      lastCount = count;
      saturatedSince = now;
    }
    if (now - saturatedSince >= stallNanos) {
      return new Result(Status.DOWN, "All application workers busy without request completions");
    }
    return new Result(Status.UP, "All application workers busy within stall threshold");
  }
}
