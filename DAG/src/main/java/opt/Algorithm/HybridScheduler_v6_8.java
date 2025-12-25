package opt.Algorithm;

import opt.Common.*;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;

public class HybridScheduler_v6_8 {

    public static List<ScheduleResult> scheduleDAG(DAGGraph graph) {
        
        Map<String, Double> upwardRanks = computeUpwardRanks(graph);

        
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

        
        Set<String> unscheduledNodes = new HashSet<>(uuidToNode.keySet());
        Set<String> zeroCostNodes = new HashSet<>();
        for (DAGNode node : graph.nodes) {
            if (node.cost == 0) {
                zeroCostNodes.add(node.uuid);
            }
        }

        int flag = 0;

        
        while (!unscheduledNodes.isEmpty()) {
            int startTimeSize = startTime.size();
            if (startTimeSize >= flag && Parameter.DEBUG) {
                System.out.println(startTimeSize + "/" + graph.nodes.size());
                flag = startTimeSize + 100;
            }
            
            List<String> zeroCostNodesToProcess = new ArrayList<>();
            for (String uuid : unscheduledNodes) {
                if (inDegree.get(uuid) == 0 && zeroCostNodes.contains(uuid)) {
                    zeroCostNodesToProcess.add(uuid);
                }
            }
            for (String uuid : zeroCostNodesToProcess) {
                int currentTime = computeEarliestStartTime(uuid, predList, finishTime, uuidToNode, availableTime);
                startTime.put(uuid, currentTime);
                finishTime.put(uuid, currentTime);
                unscheduledNodes.remove(uuid);

                for (DAGEdge edge : succList.get(uuid)) {
                    String succUuid = edge.to;
                    inDegree.put(succUuid, inDegree.get(succUuid) - 1);
                }
            }

            
            List<String> readyNodes = new ArrayList<>();
            for (String uuid : unscheduledNodes) {
                if (inDegree.get(uuid) == 0 && !zeroCostNodes.contains(uuid)) {
                    readyNodes.add(uuid);
                }
            }
            if (readyNodes.isEmpty()) {
                if (unscheduledNodes.isEmpty()) {
                    break; 
                } else {
                    continue;
                }
            }

            
            Map<String, Integer> earliestStartTimes = new HashMap<>();
            Map<String, Integer> earliestFinishTimes = new HashMap<>();
            Map<String, Double> basePriorities = new HashMap<>();

            for (String uuid : readyNodes) {
                int estWithResource = computeEarliestStartTime(uuid, predList, finishTime, uuidToNode, availableTime);
                earliestStartTimes.put(uuid, estWithResource);
                int eftWithResource = estWithResource + uuidToNode.get(uuid).cost;
                earliestFinishTimes.put(uuid, eftWithResource);

                
                double rank = upwardRanks.get(uuid);
                int priorityEFT = eftWithResource;

                double p;
                p = Parameter.alpha * rank - priorityEFT;
                basePriorities.put(uuid, p);
            }

            
            int topK = Parameter.topK; 

            readyNodes.sort((a, b) -> {
                
                int estCompare = Integer.compare(earliestStartTimes.get(a), earliestStartTimes.get(b));
                if (estCompare != 0) {
                    return estCompare;
                }
                
                return Double.compare(basePriorities.get(b), basePriorities.get(a));
            });

            List<String> candidateNodes = readyNodes.subList(0, Math.min(topK, readyNodes.size()));








            
            List<CompletableFuture<CandidateResult>> futures = new ArrayList<>();

            for (String candidate : candidateNodes) {
                CompletableFuture<CandidateResult> future = CompletableFuture.supplyAsync(() -> {
                    
                    Map<String, Integer> copyStartTime = new HashMap<>(startTime);
                    Map<String, Integer> copyFinishTime = new HashMap<>(finishTime);
                    Map<String, Integer> copyAvailableTime = new HashMap<>(availableTime);
                    Set<String> copyUnscheduled = new HashSet<>(unscheduledNodes);
                    Map<String, Integer> copyInDegree = new HashMap<>(inDegree);

                    
                    int initialMakespan = 0;
                    for (Integer ft : finishTime.values()) {
                        if (ft > initialMakespan) {
                            initialMakespan = ft;
                        }
                    }

                    
                    DAGNode node = uuidToNode.get(candidate);
                    int estCandidate = earliestStartTimes.get(candidate);
                    int finishCandidate = estCandidate + node.cost;

                    copyStartTime.put(candidate, estCandidate);
                    copyFinishTime.put(candidate, finishCandidate);
                    copyAvailableTime.put(node.typename, finishCandidate);
                    copyUnscheduled.remove(candidate);

                    for (DAGEdge edge : succList.get(candidate)) {
                        copyInDegree.put(edge.to, copyInDegree.get(edge.to) - 1);
                    }

                    
                    double efficiencyRatio = simulateGreedySchedule(
                            copyUnscheduled,
                            copyInDegree,
                            copyStartTime,
                            copyFinishTime,
                            copyAvailableTime,
                            uuidToNode,
                            succList,
                            predList,
                            upwardRanks,
                            initialMakespan,
                            node.cost
                    );

                    return new CandidateResult(candidate, efficiencyRatio);
                });

                futures.add(future);
            }

            String bestNode = null;
            double bestRatio = Double.MAX_VALUE;

            try {
                
                CompletableFuture<Void> allFutures = CompletableFuture.allOf(
                        futures.toArray(new CompletableFuture[0])
                );

                
                allFutures.join(); 

                
                for (CompletableFuture<CandidateResult> future : futures) {
                    CandidateResult res = future.get(); 
                    if (res.efficiencyRatio < bestRatio ||
                            (res.efficiencyRatio == bestRatio && succList.get(res.candidate).size() > succList.get(bestNode).size())) {
                        bestRatio = res.efficiencyRatio;
                        bestNode = res.candidate;
                    }
                }
            } catch (InterruptedException | ExecutionException e) {
                e.printStackTrace();
                
            }

            
            if (bestNode != null) {
                readyNodes.remove(bestNode);

                DAGNode finalNode = uuidToNode.get(bestNode);
                int realEst = earliestStartTimes.get(bestNode);
                int realFinish = realEst + finalNode.cost;

                startTime.put(bestNode, realEst);
                finishTime.put(bestNode, realFinish);
                availableTime.put(finalNode.typename, realFinish);

                unscheduledNodes.remove(bestNode);
                for (DAGEdge edge : succList.get(bestNode)) {
                    String succUuid = edge.to;
                    inDegree.put(succUuid, inDegree.get(succUuid) - 1);
                }
            }
        }

        
        List<ScheduleResult> scheduleResults = new ArrayList<>();
        for (String uuid : uuidToNode.keySet()) {
            DAGNode node = uuidToNode.get(uuid);
            int sTime = startTime.getOrDefault(uuid, 0);
            int fTime = finishTime.getOrDefault(uuid, 0);
            scheduleResults.add(new ScheduleResult(uuid, node.name, node.typename, sTime, fTime));
        }
        scheduleResults.sort(Comparator.comparingInt(r -> r.startTime));

        return scheduleResults;
    }


    

    
    private static class CandidateResult {
        public final String candidate;
        public final double efficiencyRatio; 

        public CandidateResult(String candidate, double efficiencyRatio) {
            this.candidate = candidate;
            this.efficiencyRatio = efficiencyRatio;
        }
    }

    
    private static double simulateGreedySchedule(
            Set<String> unscheduled,
            Map<String, Integer> inDegree,
            Map<String, Integer> startTime,
            Map<String, Integer> finishTime,
            Map<String, Integer> availableTime,
            Map<String, DAGNode> uuidToNode,
            Map<String, List<DAGEdge>> succList,
            Map<String, List<DAGEdge>> predList,
            Map<String, Double> upwardRanks,
            int initialMakespan,
            int currentNodeCost
    ) {
        
        boolean hasSchedulableNodes = false;
        for (String uuid : unscheduled) {
            if (inDegree.get(uuid) == 0 && uuidToNode.get(uuid).cost > 0) {
                hasSchedulableNodes = true;
                break;
            }
        }


        
        int finalMakespan = 0;

        
        int nodesScheduled = 0;
        int totalCostOfScheduledNodes = 0;
        int iterationCount = 0; 
        int maxIterations = unscheduled.size() * 2; 

        Set<String> zeroCostNodes = new HashSet<>();
        for (String u : unscheduled) {
            if (uuidToNode.get(u).cost == 0) {
                zeroCostNodes.add(u);
            }
        }

        while (!unscheduled.isEmpty() &&
                (nodesScheduled < Parameter.depth || Parameter.depth <= 0) &&
                iterationCount < maxIterations) {
            iterationCount++;

            
            List<String> zeroCostReady = new ArrayList<>();
            for (String uuid : unscheduled) {
                if (inDegree.get(uuid) == 0 && zeroCostNodes.contains(uuid)) {
                    zeroCostReady.add(uuid);
                }
            }

            
            if (zeroCostReady.isEmpty() && unscheduled.stream().noneMatch(uuid ->
                    inDegree.get(uuid) == 0 && !zeroCostNodes.contains(uuid))) {
                
                break;
            }

            for (String z : zeroCostReady) {
                int currentTime = computeEarliestStartTime(z, predList, finishTime, uuidToNode, availableTime);
                startTime.put(z, currentTime);
                finishTime.put(z, currentTime);
                finalMakespan = Math.max(finalMakespan, currentTime);
                unscheduled.remove(z);

                for (DAGEdge edge : succList.get(z)) {
                    String succUuid = edge.to;
                    inDegree.put(succUuid, inDegree.get(succUuid) - 1);
                }
                
            }
            if (unscheduled.isEmpty()) {
                break;
            }

            List<String> readyNodes = new ArrayList<>();
            for (String uuid : unscheduled) {
                if (inDegree.get(uuid) == 0 && !zeroCostNodes.contains(uuid)) {
                    readyNodes.add(uuid);
                }
            }
            if (readyNodes.isEmpty()) {
                
                
                break;
            }

            Map<String, Integer> estMap = new HashMap<>();
            Map<String, Integer> eftMap = new HashMap<>();
            for (String r : readyNodes) {
                int est = computeEarliestStartTime(r, predList, finishTime, uuidToNode, availableTime);
                int eft = est + uuidToNode.get(r).cost;
                estMap.put(r, est);
                eftMap.put(r, eft);
            }

            double maxPriority = Double.NEGATIVE_INFINITY;
            String bestNode = null;
            for (String r : readyNodes) {
                double rank = upwardRanks.get(r);
                
                double priority = Parameter.beta * rank - eftMap.get(r);
                if (priority > maxPriority) {
                    maxPriority = priority;
                    bestNode = r;
                }
            }


            if (bestNode != null) {
                DAGNode node = uuidToNode.get(bestNode);
                int start = estMap.get(bestNode);
                int finish = eftMap.get(bestNode);
                startTime.put(bestNode, start);
                finishTime.put(bestNode, finish);
                finalMakespan = Math.max(finalMakespan, finish);
                availableTime.put(node.typename, finish);

                unscheduled.remove(bestNode);
                for (DAGEdge edge : succList.get(bestNode)) {
                    String succUuid = edge.to;
                    inDegree.put(succUuid, inDegree.get(succUuid) - 1);
                }

                
                if (node.cost > 0) {
                    totalCostOfScheduledNodes += node.cost;
                    nodesScheduled++;
                }

                
                if (nodesScheduled >= Parameter.depth && Parameter.depth > 0) {
                    break;
                }
            }
        }

        
        return (double) (Parameter.gamma * finalMakespan - initialMakespan) / (Parameter.delta * totalCostOfScheduledNodes + currentNodeCost);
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
            int predFinish = finishTime.getOrDefault(predUuid, 0);
            int edgeCost = edge.cost;
            int arrivalTime = predFinish + edgeCost;
            if (arrivalTime > earliestStart) {
                earliestStart = arrivalTime;
            }
        }

        int resourceAvailableTime = availableTime.getOrDefault(type, 0);
        if (node.cost == 0) {
            return earliestStart;
        } else {
            return Math.max(earliestStart, resourceAvailableTime);
        }
    }

    private static Map<String, Double> computeUpwardRanks(DAGGraph graph) {
        Map<String, Double> upwardRanks = new HashMap<>();
        Map<String, List<DAGEdge>> succList = new HashMap<>();
        for (DAGNode node : graph.nodes) {
            succList.put(node.uuid, new ArrayList<>());
        }
        for (DAGEdge edge : graph.edges) {
            succList.get(edge.from).add(edge);
        }
        for (DAGNode node : graph.nodes) {
            computeUpwardRankForNode(node.uuid, graph, succList, upwardRanks);
        }
        return upwardRanks;
    }

    private static double computeUpwardRankForNode(String nodeId,
                                                   DAGGraph graph,
                                                   Map<String, List<DAGEdge>> succList,
                                                   Map<String, Double> upwardRanks) {
        if (upwardRanks.containsKey(nodeId)) {
            return upwardRanks.get(nodeId);
        }
        DAGNode node = null;
        for (DAGNode n : graph.nodes) {
            if (n.uuid.equals(nodeId)) {
                node = n;
                break;
            }
        }
        if (node == null) {
            throw new IllegalArgumentException("节点 " + nodeId + " 不存在于图中。");
        }

        double maxSuccRank = 0;
        for (DAGEdge edge : succList.get(nodeId)) {
            String succId = edge.to;
            double succRank = computeUpwardRankForNode(succId, graph, succList, upwardRanks);
            double rank = edge.cost + succRank;
            if (rank > maxSuccRank) {
                maxSuccRank = rank;
            }
        }

        double nodeRank = node.cost + maxSuccRank;
        upwardRanks.put(nodeId, nodeRank);
        return nodeRank;
    }

    private static boolean validateSchedule(List<ScheduleResult> scheduleResults,
                                            Map<String, List<DAGEdge>> predList,
                                            Map<String, DAGNode> uuidToNode) {
        Map<String, Integer> scheduledStartTimes = new HashMap<>();
        Map<String, Integer> scheduledFinishTimes = new HashMap<>();

        for (ScheduleResult result : scheduleResults) {
            scheduledStartTimes.put(result.uuid, result.startTime);
            scheduledFinishTimes.put(result.uuid, result.finishTime);
        }

        
        for (ScheduleResult result : scheduleResults) {
            String uuid = result.uuid;
            List<DAGEdge> predecessors = predList.get(uuid);
            for (DAGEdge edge : predecessors) {
                String predUuid = edge.from;
                int predFinish = scheduledFinishTimes.getOrDefault(predUuid, -1);
                if (predFinish == -1) {
                    System.err.println("前驱节点未调度: " + predUuid + " for node: " + uuid);
                    return false;
                }
                int requiredStart = predFinish + edge.cost;
                if (result.startTime < requiredStart) {
                    System.err.println("节点 " + uuid + " 的开始时间 " + result.startTime +
                            " 早于其前驱节点 " + predUuid + " 的完成时间 " + predFinish +
                            " + 边成本 " + edge.cost);
                    return false;
                }
            }
        }

        
        Map<String, Map<Integer, Integer>> resourceUsage = new HashMap<>();
        for (ScheduleResult result : scheduleResults) {
            if (result.finishTime > result.startTime) {
                String type = result.typename;
                resourceUsage.putIfAbsent(type, new HashMap<>());
                Map<Integer, Integer> timeMap = resourceUsage.get(type);
                for (int time = result.startTime; time < result.finishTime; time++) {
                    timeMap.put(time, timeMap.getOrDefault(time, 0) + 1);
                    if (timeMap.get(time) > 1) {
                        throw new RuntimeException("资源类型 " + type +
                                " 在时间 " + time + " 有冲突，多个任务同时执行！");
                    }
                }
            }
        }

        System.out.println("调度结果检查通过，没有资源冲突和依赖关系被违反的情况");
        return true;
    }
}
