package opt;

import opt.Algorithm.*;

import opt.Common.DAGGraph;
import opt.Common.DAGNode;
import opt.Common.Parameter;
import opt.Common.ScheduleResult;
import opt.Utils.*;

import java.util.List;


public class Main {



























    public static void main(String[] args) {











        String pathset[] = {"tp1_gantt_before_SyncTensorsGraph.33240_spmd", "tp2_gantt_before_SyncTensorsGraph.33240_spmd",
                "tp4_gantt_before_SyncTensorsGraph.33240_spmd", "tp8_gantt_before_SyncTensorsGraph.33240_spmd"};

        for (int i = 0; i < 4; i++) {
            System.out.println(solveAndOpt("data/" + pathset[i] + ".json", "-1"));
        }




    }

    public static void solveMultiParam() {





        String path = "gantt_before_SyncTensorsGraph.33142_spmd";

        DAGGraph graph = DAGGraphReader.readGraphFromJSON("data/" + path + ".json");

        CommunicationEdgePreprocessing.createCommunicationNodes(graph);

        for (int i = 0; i < 1; i++) {
            for (int j = 0; j < 1; j++) {
                Parameter.useDynamicEFT = i == 0;
                Parameter.priorityType = j;
                System.out.println("input node size: " + graph.nodes.size());
                long startTime = System.nanoTime();



                List<ScheduleResult> results = HybridScheduler_v4_3.scheduleDAG(graph);
                
                long endTime = System.nanoTime();
                
                long duration = endTime - startTime; 
                
                double durationInMilliseconds = duration / 1_000_000_000.0;
                System.out.println("scheduleDAG Execution time: " + durationInMilliseconds + " s");

                int totalExecutionTime = results.stream().mapToInt(r -> r.finishTime).max().orElse(0);
                System.out.println(totalExecutionTime + "\t --> useDynamicEFT: " + Parameter.useDynamicEFT + "\t priorityType: " + Parameter.priorityType);
                System.out.println("output node size: " + results.size());

                JsonSaver.saveResult(results, "output/" + path + "_" + totalExecutionTime + "_output.json", graph);
            }
        }
    }


    public static double solve(String path, String outputPath) {
        Parameter.DEBUG = false;
        DAGGraph graph = DAGGraphReader.readGraphFromJSON(path);
        CommunicationEdgePreprocessing.createCommunicationNodes(graph);
        graph.printLongestPathDistribution();
        if (Parameter.DEBUG) {
            System.out.println("input node size: " + graph.nodes.size());
            System.out.println(Parameter.alpha + " " + Parameter.beta + " " + Parameter.gamma + " " + Parameter.delta);
        }

        long startTime = System.nanoTime();





        List<ScheduleResult> results = HybridScheduler_v6_7.scheduleDAG(graph);

        
        long endTime = System.nanoTime();
        
        long duration = endTime - startTime; 
        
        double durationInMilliseconds = duration / 1_000_000_000.0;
        int totalExecutionTime = results.stream().mapToInt(r -> r.finishTime).max().orElse(0);

        if (Parameter.DEBUG) {
            System.out.println("scheduleDAG Execution time: " + durationInMilliseconds + " s");
            System.out.println("makesapn: " + totalExecutionTime);
            System.out.println("output node size: " + results.size());
        }



        if (outputPath.equals("-1"))
            outputPath = path.replace(".json", "_" + totalExecutionTime + "_output.json").replace("data", "output");
        JsonSaver.saveResult(results, outputPath, graph);
        return totalExecutionTime;
    }



    public static double solveAndOpt(String path, String outputPath) {
        
        DAGGraph graph = DAGGraphReader.readGraphFromJSON(path);
        CommunicationEdgePreprocessing.createCommunicationNodes(graph);

        if (Parameter.DEBUG) {
            System.out.println("input node size: " + graph.nodes.size());
        }

        
        long startTime = System.nanoTime();
        List<ScheduleResult> results = HybridScheduler_v6_7.scheduleDAG(graph);
        long endTime = System.nanoTime();

        
        double initialSchedulingTime = (endTime - startTime) / 1_000_000_000.0;
        int initialMakespan = results.stream().mapToInt(r -> r.finishTime).max().orElse(0);

        if (Parameter.DEBUG) {
            System.out.println("Initial scheduling time: " + initialSchedulingTime + " s");
            System.out.println("Initial makespan: " + initialMakespan);
            System.out.println("Initial schedule size: " + results.size());
        }

        
        long localSearchStartTime = System.nanoTime();

        
        int iterations = 20;      

        
        List<ScheduleResult> optimizedResults = DAGLocalSearch.iterativeOptimize(graph, results, iterations);

        long localSearchEndTime = System.nanoTime();
        double localSearchTime = (localSearchEndTime - localSearchStartTime) / 1_000_000_000.0;

        
        int finalMakespan = optimizedResults.stream().mapToInt(r -> r.finishTime).max().orElse(0);
        double improvement = initialMakespan > 0 ? ((initialMakespan - finalMakespan) * 100.0 / initialMakespan) : 0;

        
        double totalTime = initialSchedulingTime + localSearchTime;

        if (Parameter.DEBUG) {
            System.out.println("Local search time: " + localSearchTime + " s");
            System.out.println("Final makespan: " + finalMakespan);
            System.out.println("Improvement: " + String.format("%.2f%%", improvement));
            System.out.println("Total execution time: " + totalTime + " s");
            System.out.println("Final schedule size: " + optimizedResults.size());
        }

        
        if (outputPath.equals("-1"))
            outputPath = path.replace(".json", "_" + finalMakespan + "_output.json").replace("data", "output");

        JsonSaver.saveResult(optimizedResults, outputPath, graph);
        return finalMakespan;
    }














































































}
