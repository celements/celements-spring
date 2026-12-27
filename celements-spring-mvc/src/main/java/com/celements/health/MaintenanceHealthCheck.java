package com.celements.health;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

import javax.validation.constraints.NotNull;

import org.springframework.stereotype.Component;

@Component
public class MaintenanceHealthCheck implements HealthCheck {

  static final String ID = "maintenance";
  private final Path flag;

  public MaintenanceHealthCheck() {
    this(Path.of("/run/celements/maintenance"));
  }

  MaintenanceHealthCheck(Path flag) {
    this.flag = flag;
  }

  @Override
  @NotNull
  public String id() {
    return ID;
  }

  @Override
  @NotNull
  public Scope scope() {
    return Scope.READINESS;
  }

  @Override
  @NotNull
  public CompletionStage<@NotNull Result> check() {
    return CompletableFuture.completedFuture(Files.exists(flag)
        ? new Result(Status.DOWN, "Maintenance active")
        : new Result(Status.UP, "Maintenance inactive"));
  }
}
