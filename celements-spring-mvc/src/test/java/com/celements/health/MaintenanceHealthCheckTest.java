package com.celements.health;

import static org.junit.Assert.*;

import java.nio.file.Files;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.celements.health.HealthCheck.Scope;
import com.celements.health.HealthCheck.Status;

public class MaintenanceHealthCheckTest {

  @Rule
  public TemporaryFolder folder = new TemporaryFolder();

  @Test
  public void test_check_observesDrainAndRestoreWithoutRestart() throws Exception {
    var flag = folder.getRoot().toPath().resolve("maintenance");
    var check = new MaintenanceHealthCheck(flag);
    assertEquals("maintenance", check.id());
    assertEquals(Scope.READINESS, check.scope());
    assertEquals(Status.UP, check.check().toCompletableFuture().join().status());
    Files.createFile(flag);
    assertEquals(Status.DOWN, check.check().toCompletableFuture().join().status());
    Files.delete(flag);
    assertEquals(Status.UP, check.check().toCompletableFuture().join().status());
  }
}
