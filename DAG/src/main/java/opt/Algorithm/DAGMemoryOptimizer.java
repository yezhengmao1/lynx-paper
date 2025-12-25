package opt.Algorithm;

import opt.Common.*;

import java.io.BufferedWriter;
import java.io.FileWriter;
import java.io.IOException;
import java.util.*;


public class DAGMemoryOptimizer {
    
    public static class MemoryProfile {
        public double maxMemory; 
        public int peakTime;
        public String peakNode;
        public Map<Integer, Double> memoryOverTime;

        public MemoryProfile(double maxMemory, int peakTime, String peakNode, Map<Integer, Double> memoryOverTime) {
            this.maxMemory = maxMemory;
            this.peakTime = peakTime;
            this.peakNode = peakNode;
            this.memoryOverTime = memoryOverTime;
        }
    }

    
    public static class ScheduleWithMemory {
        public List<ScheduleResult> results;
        public MemoryProfile profile;

        public ScheduleWithMemory(List<ScheduleResult> results, MemoryProfile profile) {
            this.results = results;
            this.profile = profile;
        }
    }

    
    public static ScheduleWithMemory toScheduleResults(SearchSolution _solution, DAGGraph graph) {
        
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
                MemoryProfile failureProfile = new MemoryProfile(Double.MAX_VALUE, 0, "", new TreeMap<>());
                return new ScheduleWithMemory(new ArrayList<>(), failureProfile);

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

            
            availableTime.put(type, fTime);


            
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


        MemoryProfile profile = calculateMemoryUsage(graph, scheduleResults);
        return new ScheduleWithMemory(scheduleResults, profile);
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


    public static void saveMapToTxt(Map<Integer, Double> map, String filePath) {
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(filePath))) {
            
            writer.write("Time,Memory\n");

            
            for (Map.Entry<Integer, Double> entry : map.entrySet()) {
                writer.write(entry.getKey() + "," + entry.getValue() + "\n");
            }

            System.out.println("数据已成功保存到 " + filePath);
        } catch (IOException e) {
            System.err.println("保存数据时出错: " + e.getMessage());
            e.printStackTrace();
        }
    }

    
    
    public static MemoryProfile calculateMemoryUsage(DAGGraph graph, List<ScheduleResult> results) {
        
        Map<String, DAGNode> nodeMap = new HashMap<>();
        for (DAGNode node : graph.nodes) {
            nodeMap.put(node.uuid, node);
        }

        
        Map<String, Integer> uuidToDuration = new HashMap<>();
        Map<String, Double> uuidToSpacecost = new HashMap<>();
        Map<String, Integer> outDegree = new HashMap<>();
        Map<String, List<String>> preNodes = new HashMap<>();

        
        for (DAGNode node : graph.nodes) {
            uuidToDuration.put(node.uuid, node.cost);
            uuidToSpacecost.put(node.uuid, node.demand); 
            outDegree.put(node.uuid, 0);
            preNodes.put(node.uuid, new ArrayList<>());
        }

        
        for (DAGEdge edge : graph.edges) {
            outDegree.put(edge.from, outDegree.get(edge.from) + 1);
            preNodes.get(edge.to).add(edge.from);
        }

        
        int maxTime = 0;
        Map<Integer, List<String>> startTimeMap = new HashMap<>();
        Map<Integer, List<String>> endTimeMap = new HashMap<>();

        for (ScheduleResult result : results) {
            int startTime = result.getStartTime();
            int endTime = result.getFinishTime();
            String uuid = result.getUuid();

            maxTime = Math.max(maxTime, endTime);

            startTimeMap.computeIfAbsent(startTime, k -> new ArrayList<>()).add(uuid);
            endTimeMap.computeIfAbsent(endTime, k -> new ArrayList<>()).add(uuid);
        }

        
        Map<Integer, Double> memoryOverTime = new TreeMap<>();
        double currentMemory = 0;
        double maxMemory = 0;
        int peakTime = 0;
        String peakNode = "";
        
        for (int time = 0; time <= maxTime; time++) {
            
            if (startTimeMap.containsKey(time)) {
                for (String uuid : startTimeMap.get(time)) {
                    if (uuidToDuration.get(uuid) != 0) {
                        currentMemory += uuidToSpacecost.get(uuid);

                    }
                }
            }

            
            if (endTimeMap.containsKey(time)) {
                for (String uuid : endTimeMap.get(time)) {

                    
                    for (String preNode : preNodes.get(uuid)) {
                        outDegree.put(preNode, outDegree.get(preNode) - 1);

                        
                        if (outDegree.get(preNode) == 0 && uuidToDuration.get(preNode) != 0) {
                            double memToRelease = uuidToSpacecost.get(preNode);
                            currentMemory -= memToRelease;

                        }
                    }
                }
            }

            memoryOverTime.put(time, currentMemory);

            
            if (currentMemory > maxMemory) {
                maxMemory = currentMemory;
                peakTime = time;

                
                if (startTimeMap.containsKey(time) && !startTimeMap.get(time).isEmpty()) {
                    for (String uuid : startTimeMap.get(time)) {
                        if (uuidToDuration.get(uuid) != 0) {
                            peakNode = uuid;
                            break;
                        }
                    }
                }
            }
        }


        return new MemoryProfile(maxMemory, peakTime, peakNode, memoryOverTime);
    }

    
    public static List<ScheduleResult> optimizeMemoryUsage(DAGGraph graph, List<ScheduleResult> results, int localSearchSize) {
        
        MemoryProfile profile = calculateMemoryUsage(graph, results);
        System.out.println("初始峰值内存: " + profile.maxMemory + " 在时间 " + profile.peakTime +
                ", 由节点 " + profile.peakNode + " 引起");

        
        SearchSolution currentSolution = toSearchSolution(results);
        
        Map<String, ScheduleResult> uuidToResult = new HashMap<>();
        for (ScheduleResult sr : results) {
            uuidToResult.put(sr.getUuid(), sr);
        }
        int peakTime = profile.peakTime;

        
        
        Map<String, Integer> typeToTIndex = new HashMap<>();
        for (Map.Entry<String, List<String>> entry : currentSolution.solution.entrySet()) {
            String type = entry.getKey();
            List<String> nodeList = entry.getValue();
            for (int i = 0; i < nodeList.size(); i++) {
                String uuid = nodeList.get(i);
                if (uuidToResult.containsKey(uuid)) {
                    ScheduleResult sr = uuidToResult.get(uuid);
                    if (sr.getStartTime() <= peakTime && peakTime < sr.getFinishTime()) {
                        typeToTIndex.put(type, i);
                        break; 
                    }
                }
            }
        }

        
        List<ScheduleResult> bestResults = results;
        double bestMemory = profile.maxMemory;

        
        for (Map.Entry<String, Integer> typeEntry : typeToTIndex.entrySet()) {
            String type = typeEntry.getKey();
            int T_index = typeEntry.getValue();
            List<String> typeNodes = currentSolution.solution.get(type);
            int minPos = Math.max(0, T_index - localSearchSize);
            int maxPos = Math.min(typeNodes.size() - 1, T_index + localSearchSize);

            
            String T_uuid = typeNodes.get(T_index);

            
            for (int candidatePos = minPos; candidatePos <= maxPos; candidatePos++) {
                if (candidatePos == T_index) continue; 

                
                SearchSolution testSolution = new SearchSolution();
                testSolution.solution = new HashMap<>();
                for (Map.Entry<String, List<String>> e : currentSolution.solution.entrySet()) {
                    testSolution.solution.put(e.getKey(), new ArrayList<>(e.getValue()));
                }
                
                List<String> newTypeNodes = testSolution.solution.get(type);
                
                String candidateNode = newTypeNodes.get(candidatePos);
                
                newTypeNodes.remove(candidatePos);
                
                int newT_index = newTypeNodes.indexOf(T_uuid);
                
                newTypeNodes.add(newT_index, candidateNode);

                
                ScheduleWithMemory scheduleWithMemory = toScheduleResults(testSolution, graph);
                MemoryProfile testProfile = scheduleWithMemory.profile;
                System.out.println("类型 [" + type + "] 中将节点 " + candidateNode + " 移动到节点 " + T_uuid +
                        " 之前，新峰值内存 = " + String.format("%.0f", testProfile.maxMemory == Double.MAX_VALUE ? -1 : testProfile.maxMemory));

                
                if (testProfile.maxMemory < bestMemory) {
                    bestMemory = testProfile.maxMemory;
                    bestResults = scheduleWithMemory.results;
                }
            }
        }

        if (bestMemory < profile.maxMemory) {
            System.out.println("找到更好的解，优化后的峰值内存: " + bestMemory +
                    " (减少了 " + (profile.maxMemory - bestMemory) + ")");
        } else {
            System.out.println("未找到更好的解。保持原始调度。");
        }
        return bestResults;
    }

    






    
    public static List<ScheduleResult> iterativeOptimize(DAGGraph graph, List<ScheduleResult> results, int maxIterations) {
        List<ScheduleResult> currentBest = results;
        MemoryProfile initialProfile = calculateMemoryUsage(graph, currentBest);
        double initialPeakMemory = initialProfile.maxMemory;
        System.out.println("开始迭代优化。初始峰值内存: " + initialPeakMemory);
        for (int i = 0; i < maxIterations; i++) {
            List<ScheduleResult> optimized = optimizeMemoryUsage(graph, currentBest, Parameter.localSearchSize);
            MemoryProfile optimizedProfile = calculateMemoryUsage(graph, optimized);
            if (optimizedProfile.maxMemory < initialProfile.maxMemory) {
                System.out.println("迭代 " + (i + 1) + ": 内存从 " +
                        initialProfile.maxMemory + " 减少到 " + optimizedProfile.maxMemory);
                currentBest = optimized;
                initialProfile = optimizedProfile;
            } else {
                System.out.println("迭代 " + (i + 1) + ": 没有进一步改进。停止。");
                break;
            }
        }
        MemoryProfile finalProfile = calculateMemoryUsage(graph, currentBest);
        System.out.println("优化完成。最终峰值内存: " + finalProfile.maxMemory +
                " (减少了 " + (initialPeakMemory - finalProfile.maxMemory) + ")");
        return currentBest;
    }

    
    public static void printMemoryProfile(MemoryProfile profile) {
        System.out.println("最大内存: " + String.format("%.1f", profile.maxMemory));
        System.out.println("最大内存 (MB): " + String.format("%.1f", profile.maxMemory / 1024.0 / 1024.0));
        System.out.println("最大内存 (GB): " + String.format("%.1f", profile.maxMemory / 1024.0 / 1024.0 / 1024.0));

        System.out.println("峰值时间: " + profile.peakTime);
        System.out.println("峰值节点: " + profile.peakNode);
    }

    
    public static int getScheduleMakespan(List<ScheduleResult> results) {
        int makespan = 0;
        for (ScheduleResult result : results) {
            makespan = Math.max(makespan, result.getFinishTime());
        }
        return makespan;
    }
}
