package opt.Algorithm;



import opt.Common.*;

import java.util.*;
import java.util.stream.Collectors;

public class HybridScheduler_v5 {

    public static List<ScheduleResult> scheduleDAG(DAGGraph graph, int capacity) {

        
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

        
        Map<String, Integer> est = null;
        Map<String, Integer> eft = null;
        if (!Parameter.useDynamicEFT) {
            est = computeEST(graph, uuidToNode, predList);
            eft = new HashMap<>();
            for (String uuid : est.keySet()) {
                eft.put(uuid, est.get(uuid) + uuidToNode.get(uuid).cost);
            }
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

        
        Map<String, Integer> currentInDegree = new HashMap<>(inDegree);

        
        Set<String> zeroCostNodes = new HashSet<>();
        for (DAGNode node : graph.nodes) {
            if (node.cost == 0) {
                zeroCostNodes.add(node.uuid);
            }
        }

        
        int currentTime = 0;
        int resourceUsed = 0;
        PriorityQueue<Event> eventQueue = new PriorityQueue<>();

        
        Map<String, Integer> pendingSuccessors = new HashMap<>();
        for (DAGNode node : graph.nodes) {
            pendingSuccessors.put(node.uuid, succList.get(node.uuid).size());
        }

        
        Map<String, List<String>> nodeToPredecessors = new HashMap<>();
        for (DAGNode node : graph.nodes) {
            nodeToPredecessors.put(node.uuid, new ArrayList<>());
        }
        for (DAGEdge edge : graph.edges) {
            nodeToPredecessors.get(edge.to).add(edge.from);
        }

        
        while (!unscheduledNodes.isEmpty()) {

            
            while (!eventQueue.isEmpty() && eventQueue.peek().time <= currentTime) {
                Event event = eventQueue.poll();
                String nodeUuid = event.nodeUuid;
                DAGNode finishedNode = uuidToNode.get(nodeUuid);

                if (event.eventType == EventType.NODE_FINISH) {
                    
                    if (Parameter.DEBUG) {
                        System.out.println("Node finished: " + finishedNode.name + " at time: " + event.time);
                    }

                    
                    for (String predUuid : nodeToPredecessors.get(nodeUuid)) {
                        int remaining = pendingSuccessors.get(predUuid) - 1;
                        pendingSuccessors.put(predUuid, remaining);
                        if (remaining == 0) {
                            
                            DAGNode predNode = uuidToNode.get(predUuid);
                            resourceUsed -= predNode.demand;
                            if (Parameter.DEBUG) {
                                System.out.println("Releasing resources from predecessor node: " + predNode.name + " at time: " + event.time+ "\tused capacity: " + resourceUsed);
                            }
                        }
                    }
                }
            }

            
            List<String> zeroCostNodesToProcess = new ArrayList<>();
            for (String uuid : unscheduledNodes) {
                if (currentInDegree.get(uuid) == 0 && zeroCostNodes.contains(uuid)) {
                    zeroCostNodesToProcess.add(uuid);
                }
            }

            
            for (String uuid : zeroCostNodesToProcess) {
                int currentNodeTime = computeEarliestStartTime(uuid, predList, finishTime, uuidToNode, availableTime);
                startTime.put(uuid, currentNodeTime);
                finishTime.put(uuid, currentNodeTime);
                unscheduledNodes.remove(uuid);

                if (Parameter.DEBUG) {
                    System.out.println("Scheduling zero-cost node: " + uuid + " at time: " + currentNodeTime);
                }

                
                for (DAGEdge edge : succList.get(uuid)) {
                    String succUuid = edge.to;
                    currentInDegree.put(succUuid, currentInDegree.get(succUuid) - 1);
                }
            }

            
            List<String> readyNodes = new ArrayList<>();
            for (String uuid : unscheduledNodes) {
                if (currentInDegree.get(uuid) == 0) {
                    readyNodes.add(uuid);
                }
            }

            if (readyNodes.isEmpty()) {
                if (unscheduledNodes.isEmpty()) {
                    break; 
                } else {
                    throw new RuntimeException("Graph has a cycle!");
                }
            }

            
            Map<String, Integer> earliestStartTimes = new HashMap<>();
            Map<String, Integer> earliestFinishTimes = new HashMap<>();
            for (String uuid : readyNodes) {
                int estWithResource;
                if (Parameter.useDynamicEFT) {
                    estWithResource = computeEarliestStartTime(uuid, predList, finishTime, uuidToNode, availableTime);
                } else {
                    estWithResource = Math.max(est.get(uuid), availableTime.get(uuidToNode.get(uuid).typename));
                }
                earliestStartTimes.put(uuid, estWithResource);
                int eftWithResource = estWithResource + uuidToNode.get(uuid).cost;
                earliestFinishTimes.put(uuid, eftWithResource);
            }

            
            Map<String, Double> priorities = new HashMap<>();
            for (String uuid : readyNodes) {
                double rank = upwardRanks.get(uuid);
                int priorityEFT;

                DAGNode node = uuidToNode.get(uuid);
                
                if ("communication_edge".equals(node.typename)) {
                    
                    String[] parts = node.name.split("_");
                    if (parts.length == 2) {
                        String dependentName = parts[1];
                        
                        String dependentUuid = findUuidByName(uuidToNode, dependentName);
                        if (dependentUuid != null) {
                            
                            if (Parameter.useDynamicEFT) {
                                priorityEFT = earliestFinishTimes.get(dependentUuid);
                            } else {
                                priorityEFT = eft.get(dependentUuid);
                            }
                        } else {
                            
                            priorityEFT = earliestFinishTimes.get(uuid);
                        }
                    } else {
                        
                        priorityEFT = earliestFinishTimes.get(uuid);
                    }
                } else {
                    
                    if (Parameter.useDynamicEFT) {
                        priorityEFT = earliestFinishTimes.get(uuid);
                    } else {
                        priorityEFT = eft.get(uuid);
                    }
                }

                if (Parameter.DEBUG) {
                    System.out.println("Node: " + node.name + ", Rank: " + rank + ", EFT: " + priorityEFT);
                }

                
                double priority;
                if(Parameter.priorityType == 0){
                    priority = rank - priorityEFT;
                }
                else if(Parameter.priorityType == 1){
                    priority = rank;
                }
                else{
                    priority = - priorityEFT;
                }
                priorities.put(uuid, priority);
            }

            if (Parameter.DEBUG) {
                System.out.println("--------------------");
            }

            
            List<String> sortedReadyNodes = readyNodes.stream()
                    .sorted((a, b) -> Double.compare(priorities.get(b), priorities.get(a)))
                    .collect(Collectors.toList());

            boolean nodeScheduled = false;

            for (String nodeUuid : sortedReadyNodes) {
                DAGNode node = uuidToNode.get(nodeUuid);
                int estWithResource;
                if (Parameter.useDynamicEFT) {
                    estWithResource = computeEarliestStartTime(nodeUuid, predList, finishTime, uuidToNode, availableTime);
                } else {
                    estWithResource = Math.max(est.get(nodeUuid), availableTime.get(node.typename));
                }

                
                currentTime = Math.max(currentTime, estWithResource);

                
                if (resourceUsed + node.demand <= capacity) {
                    
                    startTime.put(nodeUuid, currentTime);
                    finishTime.put(nodeUuid, currentTime + node.cost);
                    resourceUsed += node.demand;
                    unscheduledNodes.remove(nodeUuid);

                    if (Parameter.DEBUG) {
                        System.out.println("Scheduling node: " + node.name + " at time: " + currentTime + " with demand: " + node.demand + "\tused capacity: " + resourceUsed);
                    }

                    
                    if (node.cost != 0) {
                        availableTime.put(node.typename, currentTime + node.cost);
                    }

                    
                    eventQueue.add(new Event(currentTime + node.cost, nodeUuid, EventType.NODE_FINISH));

                    
                    for (DAGEdge edge : succList.get(nodeUuid)) {
                        String succUuid = edge.to;
                        currentInDegree.put(succUuid, currentInDegree.get(succUuid) - 1);
                    }

                    nodeScheduled = true;
                    break; 
                }
            }

            if (!nodeScheduled) {
                
                if (!eventQueue.isEmpty()) {
                    currentTime = eventQueue.peek().time;
                } else {
                    
                    List<String> readyNodeIds = readyNodes.stream()
                            .collect(Collectors.toList());
                    
                    throw new RuntimeException("Cannot schedule any node due to resource constraints. Ready nodes: " + String.join(", ", readyNodeIds));
                }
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

    private static String findUuidByName(Map<String, DAGNode> uuidToNode, String name) {
        for (Map.Entry<String, DAGNode> entry : uuidToNode.entrySet()) {
            if (entry.getValue().name.equals(name)) {
                return entry.getKey();
            }
        }
        return null;
    }

    private static Map<String, Integer> computeEST(DAGGraph graph,
                                                   Map<String, DAGNode> uuidToNode,
                                                   Map<String, List<DAGEdge>> predList) {
        Map<String, Integer> est = new HashMap<>();
        Map<String, Integer> inDegree = new HashMap<>();

        
        for (DAGNode node : graph.nodes) {
            inDegree.put(node.uuid, predList.get(node.uuid).size());
        }

        
        Queue<String> queue = new LinkedList<>();
        for (String uuid : inDegree.keySet()) {
            if (inDegree.get(uuid) == 0) {
                queue.add(uuid);
                est.put(uuid, 0);
            }
        }

        
        while (!queue.isEmpty()) {
            String uuid = queue.poll();
            int nodeEst = est.get(uuid);
            int nodeEft = nodeEst + uuidToNode.get(uuid).cost;

            for (DAGEdge edge : graph.edges) {
                if (edge.from.equals(uuid)) {
                    String succUuid = edge.to;
                    int succEst = est.getOrDefault(succUuid, 0);
                    int arrivalTime = nodeEft + edge.cost;
                    if (arrivalTime > succEst) {
                        est.put(succUuid, arrivalTime);
                    }
                    inDegree.put(succUuid, inDegree.get(succUuid) - 1);
                    if (inDegree.get(succUuid) == 0) {
                        queue.add(succUuid);
                    }
                }
            }
        }

        return est;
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
        assert node != null;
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

}
