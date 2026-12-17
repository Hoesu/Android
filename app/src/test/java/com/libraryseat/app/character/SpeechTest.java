package com.libraryseat.app.character;

import org.junit.Test;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import java.io.File;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import javax.xml.parsers.DocumentBuilderFactory;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class SpeechTest {
    @Test public void everyLineFormatsWithItsSceneArguments() throws Exception {
        Map<String, Scene> keys = new HashMap<>();
        for (Scene scene : Scene.values()) {
            keys.put("char_" + scene.key, scene);
            for (CharacterMood mood : CharacterMood.values()) {
                keys.put("char_" + scene.key + "_" + mood.key, scene);
            }
        }
        keys.put("char_rank_first", Scene.RANK_TOP);
        keys.put("char_rank_third", Scene.RANK_TOP);
        NodeList arrays = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(new File("src/main/res/values/character.xml")).getElementsByTagName("string-array");
        EnumSet<Scene> defaults = EnumSet.noneOf(Scene.class);
        for (int i = 0; i < arrays.getLength(); i++) {
            Element array = (Element) arrays.item(i);
            String key = array.getAttribute("name");
            Scene scene = keys.get(key);
            assertTrue(key, scene != null);
            if (key.equals("char_" + scene.key)) defaults.add(scene);
            NodeList lines = array.getElementsByTagName("item");
            assertTrue(key, lines.getLength() >= 3);
            for (int j = 0; j < lines.getLength(); j++) {
                String line = String.format(lines.item(j).getTextContent(), scene.sampleArgs);
                assertTrue(key, !line.trim().isEmpty());
            }
        }
        assertEquals(EnumSet.allOf(Scene.class), defaults);
    }

    @Test public void onlyActiveViolationScenesOverrideMood() {
        EnumSet<Scene> urgent = EnumSet.of(Scene.HOME_AWAY, Scene.HOME_OVERTIME,
                Scene.IDLE_AWAY, Scene.IDLE_OVERTIME, Scene.CHOOSE_ACTION_AWAY,
                Scene.CHOOSE_ACTION_OVERTIME, Scene.EXTEND_OVERTIME);
        for (Scene scene : Scene.values()) {
            assertEquals(scene.key, urgent.contains(scene), Speech.urgent(scene));
        }
    }
}
