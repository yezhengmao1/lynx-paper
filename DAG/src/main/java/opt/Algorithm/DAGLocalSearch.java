package opt.Algorithm;

import opt.Common.*;
import opt.Utils.JsonSaver;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.stream.Collectors;


public class DAGLocalSearch {

    
    public static List<ScheduleResult> toScheduleResults(SearchSolution _solution, DAGGraph graph) {
        
        Map<String, List<String>> solution = _solution.solution;
        int nodeNum = 0;
        for (List<String> list : solution.values()) {
            nodeNum += list.size();
        }

        Map<String, Integer> pointer = new HashMap<>();
        for (String type : solution.keySet()) {
            pointer.put(type, 0);
        }


        
        Map<String, DAGNode> uuidToNode = new HashMap<>();
        Map<String, List<DAGEdge>> succList = new HashMap<>();
        Map<String, List<DAGEdge>> predList = new HashMap<>();
        Map<String, Integer> inDegree = new HashMap<>();

        
        for (DAGNode node : graph.nodes) {
            uuidToNode.put(node.uuid, node);
            succList.put(node.uuid, new ArrayList<>());
            predList.put(node.uuid, new ArrayList<>());
            inDegree.put(node.uuid, 0);
        }

        
        for (DAGEdge edge : graph.edges) {
            succList.get(edge.from).add(edge);
            predList.get(edge.to).add(edge);
            inDegree.put(edge.to, inDegree.get(edge.to) + 1);
        }

        
        Map<String, Integer> startTime = new HashMap<>();
        Map<String, Integer> finishTime = new HashMap<>();
        Map<String, Integer> availableTime = new HashMap<>();

        
        Set<String> types = new HashSet<>();
        for (DAGNode node : graph.nodes) {
            types.add(node.typename);
        }
        for (String type : types) {
            availableTime.put(type, 0);
        }

        
        while (startTime.size() < nodeNum) {
            List<String> readyNodes = new ArrayList<>();
            for (String type : solution.keySet()) {
                List<String> list = solution.get(type);
                int p = pointer.get(type);
                if (p < list.size()) {
                    String uuid = list.get(p);
                    if (inDegree.get(uuid) == 0) {
                        readyNodes.add(uuid);
                    }

                }
            }

            if (readyNodes.isEmpty()) {
                return new ArrayList<>();
            }
            
            String nodeToSchedule = readyNodes.get(0);


            
            Map<String, Integer> earliestStartTimes = new HashMap<>();
            Map<String, Integer> earliestFinishTimes = new HashMap<>();
            for (String uuid : readyNodes) {
                int estWithResource = computeEarliestStartTime(uuid, predList, finishTime, uuidToNode, availableTime);
                earliestStartTimes.put(uuid, estWithResource);
                int eftWithResource = estWithResource + uuidToNode.get(uuid).cost;
                earliestFinishTimes.put(uuid, eftWithResource);
            }

            
            DAGNode node = uuidToNode.get(nodeToSchedule);
            int estWithResource = earliestStartTimes.get(nodeToSchedule);
            int nodeCost = node.cost;
            String type = node.typename;

            pointer.put(type, pointer.get(type) + 1);

            
            startTime.put(nodeToSchedule, estWithResource);
            int fTime = estWithResource + nodeCost;
            finishTime.put(nodeToSchedule, fTime);

            
            availableTime.put(type, Integer.max(fTime, availableTime.get(type)));


            
            for (DAGEdge edge : succList.get(nodeToSchedule)) {
                String succUuid = edge.to;
                inDegree.put(succUuid, inDegree.get(succUuid) - 1);
            }
        }

        
        List<ScheduleResult> scheduleResults = new ArrayList<>();
        for (String uuid : uuidToNode.keySet()) {
            DAGNode node = uuidToNode.get(uuid);
            int sTime = startTime.get(uuid);
            int fTime = finishTime.get(uuid);
            scheduleResults.add(new ScheduleResult(uuid, node.name, node.typename, sTime, fTime));
        }

        
        scheduleResults.sort(Comparator.comparingInt(r -> r.startTime));

        return scheduleResults;
    }


    
    private static int computeEarliestStartTime(String uuid,
                                                Map<String, List<DAGEdge>> predList,
                                                Map<String, Integer> finishTime,
                                                Map<String, DAGNode> uuidToNode,
                                                Map<String, Integer> availableTime) {
        DAGNode node = uuidToNode.get(uuid);
        String type = node.typename;

        int earliestStart = 0;
        for (DAGEdge edge : predList.get(uuid)) {
            String predUuid = edge.from;
            int predFinish = finishTime.get(predUuid);
            int edgeCost = edge.cost;
            int arrivalTime = predFinish + edgeCost;
            if (arrivalTime > earliestStart) {
                earliestStart = arrivalTime;
            }
        }

        int resourceAvailableTime = availableTime.get(type);

        if (node.cost == 0) {
            
            return earliestStart;
        } else {
            return Math.max(earliestStart, resourceAvailableTime);
        }
    }

    
    public static SearchSolution toSearchSolution(List<ScheduleResult> results) {
        SearchSolution solution = new SearchSolution();
        solution.solution = new HashMap<>();

        for (ScheduleResult result : results) {
            String typename = result.getTypename();
            String uuid = result.getUuid();

            if (!solution.solution.containsKey(typename)) {
                solution.solution.put(typename, new ArrayList<>());
            }
            solution.solution.get(typename).add(uuid);
        }

        return solution;
    }

    
    private static class LocalSearchResult {
        final List<ScheduleResult> results;
        final int makespan;

        public LocalSearchResult(List<ScheduleResult> results, int makespan) {
            this.results = results;
            this.makespan = makespan;
        }
    }

    
    public static List<ScheduleResult> iterativeOptimize(DAGGraph graph, List<ScheduleResult> results, int iterations) {
        List<ScheduleResult> bestResults = new ArrayList<>(results);
        int bestMakespan = calculateMakespan(bestResults);

        for (int iter = 0; iter < iterations; iter++) {

            boolean improved = false;

            
            SearchSolution currentSolution = toSearchSolution(bestResults);

            
            List<String> commNodes = currentSolution.solution.getOrDefault("communication", new ArrayList<>());
            if (commNodes.isEmpty()) {
                
                break;
            }

            
            for (int i = 0; i < commNodes.size(); i++) {
                String nodeUuid = commNodes.get(i);
                List<String> originalCommNodes = new ArrayList<>(commNodes);
                final int nodeIndex = i;

                
                List<CompletableFuture<LocalSearchResult>> futures = new ArrayList<>();

                for (int newPos = Math.max(0, i - Parameter.localSearchSize);
                     newPos <= Math.min(commNodes.size() - 1, i + Parameter.localSearchSize);
                     newPos++) {

                    if (newPos == i) continue; 

                    final int targetPos = newPos;

                    
                    CompletableFuture<LocalSearchResult> future = CompletableFuture.supplyAsync(() -> {
                        
                        List<String> newCommNodes = new ArrayList<>(originalCommNodes);
                        newCommNodes.remove(nodeIndex);
                        newCommNodes.add(targetPos, nodeUuid);

                        
                        SearchSolution newSolution = new SearchSolution();
                        newSolution.solution = new HashMap<>(currentSolution.solution);
                        newSolution.solution.put("communication", newCommNodes);

                        
                        List<ScheduleResult> newResults = toScheduleResults(newSolution, graph);
                        if (newResults.isEmpty()) {
                            
                            return new LocalSearchResult(new ArrayList<>(), Integer.MAX_VALUE);
                        }

                        int newMakespan = calculateMakespan(newResults);
                        return new LocalSearchResult(newResults, newMakespan);
                    });

                    futures.add(future);
                }

                try {
                    
                    CompletableFuture<Void> allFutures = CompletableFuture.allOf(
                            futures.toArray(new CompletableFuture[0])
                    );

                    
                    allFutures.join();

                    
                    LocalSearchResult bestLocalResult = null;
                    for (CompletableFuture<LocalSearchResult> future : futures) {
                        LocalSearchResult result = future.get();
                        if (result.results.isEmpty()) continue;

                        if (bestLocalResult == null || result.makespan < bestLocalResult.makespan) {
                            bestLocalResult = result;
                        }
                    }

                    
                    if (bestLocalResult != null && bestLocalResult.makespan < bestMakespan) {
                        bestMakespan = bestLocalResult.makespan;
                        bestResults = bestLocalResult.results;
                        improved = true;
                        break;
                    }

                } catch (InterruptedException | ExecutionException e) {
                    
                    e.printStackTrace();
                }

                if (improved) {
                    
                    break;
                }
            }

            System.out.println("Iteration " + iter + " / " + iterations + ": best makespan = " + bestMakespan);
            if (!improved) {
                
                System.out.println("No improvement found in iteration " + iter);
                break;
            }
        }

        SearchSolution _S = toSearchSolution(bestResults);
        List<ScheduleResult> res = toScheduleResults(_S, graph);

        return bestResults;
    }

    
    private static int calculateMakespan(List<ScheduleResult> results) {
        return results.stream()
                .mapToInt(r -> r.finishTime)
                .max()
                .orElse(0);
    }
}
