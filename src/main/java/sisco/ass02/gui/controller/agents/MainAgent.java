package sisco.ass02.gui.controller.agents;

import sisco.ass02.gui.controller.monitor.SimulationState;
import sisco.ass02.gui.view.SimulationView;
import sisco.ass02.util.Partition;
import sisco.ass02.model.Body;
import sisco.ass02.model.geometry.V2d;
import sisco.ass02.config.SimulationConfig;
import sisco.ass02.model.Model;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainAgent extends Thread {

    private final Model model;
    private final SimulationConfig config;
    private final SimulationView view;
    private final SimulationState monitor;

    public MainAgent(Model model, SimulationConfig config, SimulationView view, SimulationState monitor) {
        this.model = model;
        this.config = config;
        this.view = view;
        this.monitor = monitor;
    }

    @Override
    public void run() {
        double vt = 0;
        var bodies = model.bodies();

        var chunks = Partition.chunks(bodies, config.nThreads());

        long startTime = System.nanoTime();
        log("Starting tasked simulation with " + bodies.size() + " bodies - "  + chunks.size() + " threads - " + config.nSteps() + " steps...");

        var velocityTasks = chunks.stream()
                .map(c -> Executors.callable(() -> c.forEach(this::computeVelocity)))
                .toList();
        var positionTasks = chunks.stream()
                .map(c -> Executors.callable(() -> c.forEach(b -> b.updatePos(config.dt()))))
                .toList();

        try (ExecutorService executor = Executors.newFixedThreadPool(chunks.size())) {
            for (int i = 0; i < config.nSteps(); i++) {
                monitor.waitIfSuspended();
                if (monitor.isStopped()) break;

                executor.invokeAll(velocityTasks);
                executor.invokeAll(positionTasks);

                vt = vt + config.dt();
                this.view.display(bodies, vt, i);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        }

        if (config.testing()) {
            bodies.stream().sorted().forEach(System.out::println);
        }

        long elapsedNs = System.nanoTime() - startTime;
        log(String.format("Simulation completed in %.3f s", elapsedNs / 1e9));
    }

    private void computeVelocity(Body b) {
        V2d totalForce = model.totalForceOn(b);
        V2d acc = new V2d(totalForce).scalarMul(1.0 / b.getMass());
        b.updateVelocity(acc, this.config.dt());
    }

    private static void log(String msg) {
        System.out.println("[" + System.currentTimeMillis() + "] " + msg);
    }
}
