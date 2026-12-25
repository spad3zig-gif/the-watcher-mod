"""Writes the advancements from the list in story/Feat.java, so that there is only one list."""
import json, os, re, sys
root = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..')
src = open(os.path.join(root, 'src/main/java/com/doctornowhere/story/Feat.java')).read()
out = os.path.join(root, 'src/main/resources/data/doctor_nowhere/advancement/war')
os.makedirs(out, exist_ok=True)
lang_file = os.path.join(root, 'src/main/resources/assets/doctor_nowhere/lang/en_us.json')
lang = json.load(open(lang_file))
ids = set()
for name, parent, title, text, icon, frame in re.findall(r'^\t([A-Z]+)\("([A-Z]*)", "([^"]*)", "([^"]*)", "([^"]*)", "([a-z]+)", ', src, re.M):
    i = name.lower()
    ids.add(i)
    display = {'icon': {'id': icon}, 'title': {'translate': f'advancements.doctor_nowhere.{i}.title'},
               'description': {'translate': f'advancements.doctor_nowhere.{i}.text'}, 'frame': frame,
               'announce_to_chat': frame != 'task', 'show_toast': name != 'ROOT'}
    if name == 'ROOT': display['background'] = 'minecraft:gui/advancements/backgrounds/stone'
    if name in ('QUIET', 'RISE', 'LOST'): display['hidden'] = True
    a = {'display': display, 'criteria': {'done': {'trigger': 'minecraft:impossible'}}}
    if parent: a['parent'] = 'doctor_nowhere:war/' + parent.lower()
    json.dump(a, open(os.path.join(out, i + '.json'), 'w'), indent='\t')
    lang[f'advancements.doctor_nowhere.{i}.title'] = title
    lang[f'advancements.doctor_nowhere.{i}.text'] = text
json.dump(lang, open(lang_file, 'w'), indent=1, ensure_ascii=False)
print(len(ids), 'advancements')
