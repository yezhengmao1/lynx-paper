package opt.Utils;

import opt.Common.DAGGraph;
import opt.Common.ScheduleResult;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;

import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class JsonSaver {

    
    public static List<ScheduleResult> saveResult(List<ScheduleResult> results, String outputPath, DAGGraph graph) {
        
        List<ScheduleResult> modifiedResults = new ArrayList<>();

        
        JSONObject root = new JSONObject();

        
        JSONArray nodesArray = new JSONArray();

        
        for (ScheduleResult result : results) {
            if(graph.mergedCommunicationNodes.contains(result.name)) {
                String[] info = result.name.split("#");

                
                ScheduleResult firstNode = new ScheduleResult();
                firstNode.typename = result.typename;
                firstNode.name = info[0];
                firstNode.uuid = result.uuid.split("_")[0];
                firstNode.startTime = result.startTime;
                firstNode.finishTime = result.startTime + Integer.parseInt(info[2]);
                modifiedResults.add(firstNode);

                
                ScheduleResult secondNode = new ScheduleResult();
                secondNode.typename = result.typename;
                secondNode.name = info[1];
                secondNode.uuid = result.uuid.split("_")[1];
                secondNode.startTime = result.finishTime - Integer.parseInt(info[3]);
                secondNode.finishTime = result.finishTime;
                modifiedResults.add(secondNode);



                
                JSONObject node = new JSONObject();
                node.put("typename", firstNode.getTypename());
                node.put("name", firstNode.getName());
                node.put("uuid", firstNode.getUuid());
                node.put("startTime", firstNode.getStartTime());
                node.put("endTime", firstNode.getFinishTime());
                nodesArray.add(node);

                JSONObject node1 = new JSONObject();
                node1.put("typename", secondNode.getTypename());
                node1.put("name", secondNode.getName());
                node1.put("uuid", secondNode.getUuid());
                node1.put("startTime", secondNode.getStartTime());
                node1.put("endTime", secondNode.getFinishTime());
                nodesArray.add(node1);
            } else {
                
                modifiedResults.add(result);

                
                JSONObject node = new JSONObject();
                node.put("typename", result.getTypename());
                node.put("name", result.getName());
                node.put("uuid", result.getUuid());
                node.put("startTime", result.getStartTime());
                node.put("endTime", result.getFinishTime());
                nodesArray.add(node);
            }
        }

        
        root.put("nodes", nodesArray);

        
        try (FileWriter fileWriter = new FileWriter(outputPath)) {
            
            String jsonString = root.toJSONString();
            fileWriter.write(jsonString);
        } catch (IOException e) {
            System.err.println("保存 JSON 文件时发生错误: " + e.getMessage());
            e.printStackTrace();
        }

        return modifiedResults;
    }
}
