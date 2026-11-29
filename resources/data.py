from enum import Enum, auto

from mcresources import ResourceManager
from mcresources.type_definitions import Json

from mcresources import utils
from typing import Dict

class Size(Enum):
    tiny = auto()
    very_small = auto()
    small = auto()
    normal = auto()
    large = auto()
    very_large = auto()
    huge = auto()


class Weight(Enum):
    very_light = auto()
    light = auto()
    medium = auto()
    heavy = auto()
    very_heavy = auto()

DROP_ENTITIES: Dict[str, str] = {
    'Sheep':     '10',
    'Alpaca':    '10',
    'Goat':      '10',
    'Deer':      '10',
    'Gazelle':   '10',
    'Bongo':     '10',
    'Pigs':      '10',
    'Equines':   '20',
    'Bears':     '20',
    'Caribou':   '20',
    'Wildebeest':'20',
    'Bovines':   '50',
    'Moose':     '50',
}

def generate(rm: ResourceManager):

    # 1.20 reads tags/entity_types; mcresources' entity_tag() writes the 1.21 tags/entity_type folder
    rm.tag('drops_bladders_50', 'entity_types', 'tfc:cow', 'tfc:musk_ox', 'tfc:yak', 'tfc:moose')
    rm.tag('drops_bladders_20', 'entity_types', 'tfc:horse', 'tfc:mule', 'tfc:donkey', 'tfc:grizzly_bear', 'tfc:polar_bear', 'tfc:black_bear', 'tfc:panda',
           'tfc:caribou', 'tfc:wildebeest')
    rm.tag('drops_bladders_10', 'entity_types', 'tfc:sheep', 'tfc:alpaca', 'tfc:goat', 'tfc:deer', 'tfc:gazelle', 'tfc:pig', 'tfc:boar', 'tfc:bongo')

    rm.item_tag('waterflasks:flasks', 'waterflasks:iron_flask', 'waterflasks:leather_flask', 'waterflasks:red_steel_flask')

    item_size(rm, 'waterflasks', '#waterflasks:flasks', Size.very_small, Weight.very_heavy)

    ### MISC DATA ###
    chances = ('10', '20', '50')
    global_loot_modifiers(rm, *['waterflasks:bladders_%s' % i for i in chances])
    for chance in chances: ## todo: fix GLM generation, need bare int here in output for Count, autoconverts to "1" on output
        global_loot_modifier(rm, 'bladders_%s' % chance, 'waterflasks:add_item', {'item': utils.item_stack({"id": 'waterflasks:bladder', "Count": 1}), 'chance': float(chance) / 100}, match_entity_tag('waterflasks:drops_bladders_%s' % chance))

def global_loot_modifier(rm: ResourceManager, name: str, mod_type: str, data_in: Json, *conditions: utils.Json):
    rm.write(('data', rm.domain, 'loot_modifiers', name), {
        'type': mod_type,
        'conditions': [c for c in conditions],
        **data_in
    })


# note for the mcresources dev: these work exactly the same as tags so if you implement this, do it like that
def global_loot_modifiers(rm: ResourceManager, *modifiers: str):
    rm.write(('data', 'forge', 'loot_modifiers', 'global_loot_modifiers'), {
        'replace': False,
        'entries': [m for m in modifiers]
    })


def match_entity_tag(tag: str):
    return {
        'condition': 'minecraft:entity_properties',
        'predicate': {
            'type': '#' + tag
        },
        'entity': 'this'
    }


def item_size(rm: ResourceManager, name_parts: utils.ResourceIdentifier, ingredient: utils.Json, size: Size, weight: Weight):
    rm.data(('tfc', 'item_sizes', name_parts), {
        'ingredient': utils.ingredient(ingredient),
        'size': size.name,
        'weight': weight.name
    })
