import { Select, Tag, Typography } from 'antd';

const { Text } = Typography;

const OPERATORS = [
    { value: 'AND', label: 'AND' },
    { value: 'OR', label: 'OR' },
    { value: 'XOR', label: 'XOR' },
];

const LETTERS = ['a', 'b', 'c', 'd', 'e', 'f', 'g', 'h'];

function normalizeSpec(spec, index) {
    const source = spec && typeof spec === 'object' ? spec : {};
    return {
        operator: index === 0 ? 'AND' : ['OR', 'XOR'].includes(source.operator) ? source.operator : 'AND',
    };
}

export function LogicInputsEditor({ node, definition, onChange }) {
    const inputCount = Math.max(0, node.inputCount ?? definition.inputs);
    const raw = Array.isArray(node.config?.inputs) ? node.config.inputs : [];
    const rows = Array.from({ length: inputCount }, (_, index) => normalizeSpec(raw[index], index));

    const update = (index, patch) => {
        onChange('inputs', rows.map((row, rowIndex) => ({
            operator: rowIndex === index ? patch.operator ?? row.operator : row.operator,
        })));
    };

    const preview = rows.map((row, index) => {
        const variable = LETTERS[index] ?? `input${index + 1}`;
        return index === 0 ? variable : `${row.operator} ${variable}`;
    }).join(' ');

    return (<div className="calc-inputs">
      <div className="calc-inputs-head">
        <span>Inputs</span>
        <Text type="secondary">Choose AND, OR, or XOR between inputs. AND is evaluated before XOR, and XOR before OR.</Text>
      </div>
      <div className="calc-rows">
        {rows.map((row, index) => (<div key={index} className="logic-row">
            <Tag color={index === 0 ? 'blue' : 'default'} variant="filled">{index + 1}</Tag>
            {index === 0
                ? <span className="calc-op">=</span>
                : <Select className="logic-operator" size="small" value={row.operator} options={OPERATORS} onChange={(operator) => update(index, { operator })} aria-label={`Operator for input ${index + 1}`}/>}
            <span className="calc-message-hint">{`input: 第 ${index + 1} 个节点，输出：msg.${node.config?.property || 'payload'}`}</span>
          </div>))}
      </div>
      <div className="calc-preview">
        <Text type="secondary">Formula</Text>
        <code>{preview || '—'}</code>
      </div>
    </div>);
}
